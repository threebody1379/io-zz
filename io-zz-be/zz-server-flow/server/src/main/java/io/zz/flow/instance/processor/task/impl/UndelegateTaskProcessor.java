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
import io.zz.uc.user.UserApi;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 解除委托（任务动作）：代办人退回 / 委托人收回，待办回到委托人。
 * <p>
 * 引擎侧 {@code resolveTask}（assignee 回到 owner），本表受理人改回委托人并清空委托信息，
 * 同样不新增记录，会签阈值与顺序轮次不变。
 */
@Slf4j
@Component
public class UndelegateTaskProcessor extends AbstractInstanceTaskProcessor {

    public UndelegateTaskProcessor(InstanceTaskService instanceTaskService,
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
        requireOperatorId(operator, "请先登录后再操作");

        InstanceTask task = context.requireTask();
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法解除委托");
        Zssert.check(task.getOwnerId() != null,
                ResultCode.INVALID_PARAMS, "该任务不在委托中");
        // 委托人可收回，代办人可退回
        Zssert.check(Objects.equals(task.getOwnerId(), operator.getOperatorId())
                        || Objects.equals(task.getAssigneeId(), operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只有委托人本人或代办人可解除委托");

        Zssert.check(runtimeGateway.resolveDelegation(task.getFlowableTaskId(), task.getOwnerId()),
                ResultCode.INVALID_PARAMS, "该任务已不在委托中，请刷新后重试");

        String ownerName = StringUtils.defaultIfBlank(task.getOwnerName(), operator.getOperatorName());
        updateTask(task.getId(), w -> w
                .set(InstanceTask::getAssigneeId, task.getOwnerId())
                .set(InstanceTask::getAssigneeName, ownerName)
                .set(InstanceTask::getOwnerId, null)
                .set(InstanceTask::getOwnerName, null)
                .set(InstanceTask::getDelegateTime, null)
                .set(InstanceTask::getComment, handoverComment("解除委托，回到", ownerName, param.getComment()))
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId()));
        log.info("委托已解除：instanceId={}, node={}, owner={}",
                task.getInstanceId(), task.getNodeName(), ownerName);

        return ProcessResult.success(InstanceTaskService.DelegateDTO.builder()
                .task(taskDTO(task.getId(), true))
                .assigneeName(ownerName)
                .build());
    }

    /** 解除委托参数 */
    @Data
    public static class Param {
        /** 解除原因（代办人退回 / 委托人收回） */
        private String comment;
    }
}
