package io.zz.flow.instance.processor.task.impl;

import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.AbstractInstanceTaskProcessor;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.uc.user.UserApi;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 委托 / 代办（任务动作）：把本人未办理的待办委托给指定人员代为办理。
 * <p>
 * 引擎侧走 {@code delegateTask}（owner=委托人，assignee=代办人，delegationState=PENDING），
 * 本表原地改派受理人并把委托人记入 owner：不新增记录，会签阈值与顺序轮次都不变，
 * 代办人办结后仍可追溯到委托人。
 */
@Slf4j
@Component
public class DelegateTaskProcessor extends AbstractInstanceTaskProcessor {

    public DelegateTaskProcessor(InstanceTaskService instanceTaskService,
                                 InstanceService instanceService,
                                 InstanceTaskMapper instanceTaskMapper,
                                 ProcessRuntimeGateway runtimeGateway,
                                 InstanceTaskSynchronizer taskSynchronizer,
                                 UserApi userApi) {
        super(instanceTaskService, instanceService, instanceTaskMapper,
                runtimeGateway, taskSynchronizer, userApi);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        requireOperatorId(operator, "请先登录后再委托");
        Zssert.checkNonNull(param.getTargetUserId(), ResultCode.INVALID_PARAMS, "请选择代办人");

        InstanceTask task = context.requireTask();
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法委托");
        Zssert.check(task.getAssigneeId() != null,
                ResultCode.INVALID_PARAMS, "公共待办请先签收后再委托");
        Zssert.check(task.getAssigneeId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能委托自己的待办");

        Long targetUserId = param.getTargetUserId();
        Zssert.check(!targetUserId.equals(task.getAssigneeId()),
                ResultCode.INVALID_PARAMS, "不能委托给自己");
        // 会签 / 加签：目标人已在当前节点中时无需再委托
        Zssert.check(!hasApprovalRecord(task.getFlowableTaskId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该人员已在当前节点中，无需委托");

        InstanceService.InstanceDTO instance = instanceOf(task.getInstanceId());
        Zssert.check(instance != null && instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无法委托");

        UserApi.UserVO target = fetchUser(targetUserId);
        Zssert.checkNonNull(target, ResultCode.INVALID_PARAMS, "代办人不存在");
        String targetName = displayName(target);

        Zssert.check(runtimeGateway.delegateTask(task.getFlowableTaskId(),
                        task.getAssigneeId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该任务已被处理，请刷新后重试");

        // 原地改派：owner 记录委托人（链式委托保留最初的委托人），assignee 改为代办人。
        // 不新增记录，会签阈值与顺序轮次都不变；委托人仍可按 ownerId 查到「委托出去」的待办
        Long ownerId = task.getOwnerId() != null ? task.getOwnerId() : task.getAssigneeId();
        String ownerName = StringUtils.defaultIfBlank(task.getOwnerName(), operator.getOperatorName());
        updateTask(task.getId(), w -> w
                .set(InstanceTask::getOwnerId, ownerId)
                .set(InstanceTask::getOwnerName, ownerName)
                .set(InstanceTask::getAssigneeId, targetUserId)
                .set(InstanceTask::getAssigneeName, targetName)
                .set(InstanceTask::getDelegateTime, LocalDateTime.now())
                .set(InstanceTask::getComment, handoverComment("委托给", targetName, param.getComment()))
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId()));
        log.info("待办已委托：instanceId={}, node={}, owner={}, assignee={}",
                task.getInstanceId(), task.getNodeName(), ownerId, targetUserId);

        return ProcessResult.success(InstanceTaskService.DelegateDTO.builder()
                .task(taskDTO(task.getId(), true))
                .ownerName(ownerName)
                .assigneeName(targetName)
                .build());
    }

    /** 委托参数 */
    @Data
    public static class Param {
        /** 代办人ID */
        private Long targetUserId;
        /** 委托说明 */
        private String comment;
    }
}
