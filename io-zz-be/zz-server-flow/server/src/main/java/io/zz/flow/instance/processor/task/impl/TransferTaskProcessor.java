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
import org.springframework.stereotype.Component;

/**
 * 转交待办（任务动作）：把本人未办理的待办转交给指定人员。
 * <p>
 * 转交是「原地改派」：记录归属改为目标人，转出人不再看到该待办；
 * 会签节点转交是「替换名额」而非加人，审批记录总数与会签阈值都不变。
 */
@Slf4j
@Component
public class TransferTaskProcessor extends AbstractInstanceTaskProcessor {

    public TransferTaskProcessor(InstanceTaskService instanceTaskService,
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
        requireOperatorId(operator, "请先登录后再转交");
        Zssert.checkNonNull(param.getTargetUserId(), ResultCode.INVALID_PARAMS, "请选择转交人");

        InstanceTask task = context.requireTask();
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法转交");
        Zssert.check(task.getAssigneeId() != null,
                ResultCode.INVALID_PARAMS, "公共待办请先签收后再转交");
        Zssert.check(task.getAssigneeId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能转交自己的待办");

        Long targetUserId = param.getTargetUserId();
        Zssert.check(!targetUserId.equals(task.getAssigneeId()),
                ResultCode.INVALID_PARAMS, "不能转交给自己");

        UserApi.UserVO target = fetchUser(targetUserId);
        Zssert.checkNonNull(target, ResultCode.INVALID_PARAMS, "转交人不存在");
        String targetName = displayName(target);

        InstanceService.InstanceDTO instance = instanceOf(task.getInstanceId());
        Zssert.check(instance != null && instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无法转交");
        // 会签：目标人已在当前节点中时无需转交
        Zssert.check(!hasApprovalRecord(task.getFlowableTaskId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该人员已在当前节点中，无需转交");

        Zssert.check(runtimeGateway.transferTask(task.getFlowableTaskId(),
                        task.getAssigneeId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该任务已被处理，请刷新后重试");

        // 原地改派：记录归属改为目标人，顺序会签的轮次与会签记录总数都不变，
        // 转出人因此查不到该待办；转交痕迹保留在审批意见与修改人上
        applyTransfer(task, targetUserId, targetName, param.getComment(), operator);
        log.info("待办已转交：instanceId={}, node={}, from={}, to={}",
                task.getInstanceId(), task.getNodeName(), task.getAssigneeId(), targetUserId);

        return ProcessResult.success(InstanceTaskService.TransferDTO.builder()
                .task(taskDTO(task.getId(), true))
                .assigneeName(targetName)
                .build());
    }

    /** 转交参数 */
    @Data
    public static class Param {
        /** 目标受理人ID */
        private Long targetUserId;
        /** 转交原因 */
        private String comment;
    }
}
