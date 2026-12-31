package io.zz.flow.instance.processor.task.impl;

import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.AbstractInstanceTaskProcessor;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import io.zz.mdm.person.PersonApi;
import io.zz.flow.instance.runtime.PersonResolver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 处理审批超时（内部任务动作）：按节点 approvalPolicy.timeout 扫描实例的待办，超过限时后
 * 自动通过（TO_PASS）/ 自动驳回（TO_REFUSE）/ 催办（NOTIFY，当前无消息通道，跳过）。
 * <p>
 * 已办理的待办不会再被扫描到，天然幂等；由运行时补偿任务按实例ID驱动，同一批待办与
 * {@link ApproveTaskProcessor} 共用会签阈值、顺序轮次与办理留痕口径。
 */
@Slf4j
@Component
public class TimeoutTaskProcessor extends AbstractInstanceTaskProcessor {

    public TimeoutTaskProcessor(InstanceTaskService instanceTaskService,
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
        Long instanceId = context.requireInstanceId();
        WebOperator operator = context.getOperator();
        List<InstanceTask> pendings = pendingTasks(instanceId);
        if (CollectionUtils.isEmpty(pendings)) {
            return ProcessResult.success(0);
        }
        InstanceService.InstanceDTO instance = instanceOf(instanceId);
        if (instance == null || instance.getStatus() != Instance.Status.RUNNING) {
            return ProcessResult.success(0);
        }
        int handled = 0;
        for (InstanceTask task : pendings) {
            ProcessRuntimeGateway.TaskPolicy policy = runtimeGateway.taskPolicy(
                    instance.getFlowableDefId(), task.getNodeId());
            ProcessRuntimeGateway.TaskPolicy.Timeout timeout = policy.effectiveTimeout();
            if (timeout == null) {
                continue;
            }
            // 顺序会签只允许当前轮到的审批人超时处理，避免后序人员被提前「代签」打乱顺序
            if (ProcessRuntimeGateway.TaskPolicy.NEXT.equals(policy.taskMode())
                    && !isApproveTurn(task, pendings)) {
                continue;
            }
            LocalDateTime deadline = timeout.deadlineOf(task.getCreateTime());
            if (deadline == null || deadline.isAfter(LocalDateTime.now())) {
                continue;
            }
            if (ProcessRuntimeGateway.TaskPolicy.TO_REFUSE.equals(timeout.getType())) {
                // 超时自动驳回：终止流程实例并回填终态，其余待办取消
                runtimeGateway.deleteProcessInstance(instance.getFlowableProcessInstanceId(),
                        "审批超时自动驳回");
                markDone(task, InstanceTask.Action.REJECTED, "审批超时自动驳回", operator);
                taskSynchronizer.cancelPending(instanceId, task.getId(), operator);
                instanceService.finish(instanceId, Instance.Status.REJECTED, operator);
                handled++;
                break;
            }
            if (ProcessRuntimeGateway.TaskPolicy.NOTIFY.equals(timeout.getType())) {
                // 催办依赖消息通道，当前未接入：跳过（避免每轮重复提醒）
                continue;
            }
            // 默认 TO_PASS：超时自动通过
            // 会签 / 有加签人的节点里超时只代表该审批人投同意票，未达阈值时不能办结引擎任务（其余人仍需审批）
            if (multiApprove(task, policy) && !reachThreshold(task, policy)) {
                markDone(task, InstanceTask.Action.APPROVED, "审批超时自动通过", operator);
                handled++;
                log.info("会签超时自动通过（未达阈值，继续等待其余审批人）：instanceId={}, node={}",
                        instanceId, task.getNodeName());
                continue;
            }
            try {
                runtimeGateway.completeTask(task.getFlowableTaskId(), null);
            } catch (Exception e) {
                log.warn("审批超时自动通过失败（任务可能已办结）：flowableTaskId={}", task.getFlowableTaskId(), e);
                continue;
            }
            taskSynchronizer.cancelSiblings(task, operator);
            markDone(task, InstanceTask.Action.APPROVED, "审批超时自动通过", operator);
            handled++;
            log.info("审批超时自动通过：instanceId={}, node={}", instanceId, task.getNodeName());
        }
        return ProcessResult.success(handled);
    }
}
