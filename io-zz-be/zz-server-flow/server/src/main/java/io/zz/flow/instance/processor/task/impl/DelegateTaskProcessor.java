package io.zz.flow.instance.processor.task.impl;

import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.AbstractInstanceTaskProcessor;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.mdm.person.PersonApi;
import io.zz.flow.instance.runtime.PersonResolver;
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
                                 PersonResolver personResolver) {
        super(instanceTaskService, instanceService, instanceTaskMapper,
                runtimeGateway, taskSynchronizer, personResolver);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        Zssert.checkNonNull(param.getTargetPersonId(), ResultCode.INVALID_PARAMS, "请选择代办人");

        InstanceTask task = context.requireTask();
        assertOwnedPendingTask(task, operator, "委托");

        Long targetPersonId = param.getTargetPersonId();
        Zssert.check(!targetPersonId.equals(task.getAssigneePersonId()),
                ResultCode.INVALID_PARAMS, "不能委托给自己");
        // 会签 / 加签：目标人已在当前节点中时无需再委托
        Zssert.check(!hasApprovalRecord(task.getFlowableTaskId(), targetPersonId),
                ResultCode.INVALID_PARAMS, "该人员已在当前节点中，无需委托");

        PersonApi.PersonVO target = fetchPerson(targetPersonId);
        Zssert.checkNonNull(target, ResultCode.INVALID_PARAMS, "代办人不存在");
        String targetName = displayName(target);

        Zssert.check(runtimeGateway.delegateTask(task.getFlowableTaskId(),
                        task.getAssigneePersonId(), targetPersonId),
                ResultCode.INVALID_PARAMS, "该任务已被处理，请刷新后重试");

        // 原地改派：owner 记录委托人（链式委托保留最初的委托人），assignee 改为代办人。
        // 不新增记录，会签阈值与顺序轮次都不变；委托人仍可按 ownerPersonId 查到「委托出去」的待办
        Long ownerPersonId = task.getOwnerPersonId() != null ? task.getOwnerPersonId() : task.getAssigneePersonId();
        String ownerPersonName = StringUtils.defaultIfBlank(task.getOwnerPersonName(), operator.getOperatorName());
        updateTask(task.getId(), operator, w -> w
                .set(InstanceTask::getOwnerPersonId, ownerPersonId)
                .set(InstanceTask::getOwnerPersonName, ownerPersonName)
                .set(InstanceTask::getAssigneePersonId, targetPersonId)
                .set(InstanceTask::getAssigneePersonName, targetName)
                .set(InstanceTask::getDelegateTime, LocalDateTime.now())
                .set(InstanceTask::getComment, handoverComment("委托给", targetName, param.getComment())));
        log.info("待办已委托：instanceId={}, node={}, owner={}, assignee={}",
                task.getInstanceId(), task.getNodeName(), ownerPersonId, targetPersonId);

        return ProcessResult.success(InstanceTaskService.DelegateDTO.builder()
                .task(taskDTO(task.getId(), true))
                .ownerPersonName(ownerPersonName)
                .assigneePersonName(targetName)
                .build());
    }

    /** 委托参数 */
    @Data
    public static class Param {
        /** 代办人ID */
        private Long targetPersonId;
        /** 委托说明 */
        private String comment;
    }
}
