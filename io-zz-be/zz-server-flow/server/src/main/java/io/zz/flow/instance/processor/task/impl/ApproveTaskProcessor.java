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
import io.zz.mdm.person.PersonApi;
import io.zz.flow.instance.runtime.PersonResolver;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 审批办理（任务动作）：同意（办结任务推进流程）/ 驳回（终止流程实例）。
 * <p>
 * 指定审批人的任务仅本人可办；公共待办（未指定审批人）任一登录用户可签收办理。
 * 同一 Flowable 任务的其余候选待办在办结后置为取消；流程走完时实例置为已通过，
 * 驳回时实例置为已驳回并取消其余待办。会签 / 加签未达通过阈值前只留办理记录，不推进引擎。
 */
@Slf4j
@Component
public class ApproveTaskProcessor extends AbstractInstanceTaskProcessor {

    public ApproveTaskProcessor(InstanceTaskService instanceTaskService,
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
        Long operatorId = requirePersonId(operator, "请先登录后再办理");
        Zssert.checkNonNull(param.getAction(), "办理动作不能为空");

        InstanceTask task = context.requireTask();
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "任务已办理，请勿重复操作");

        InstanceService.InstanceDTO instance = Optional.ofNullable(instanceOf(task.getInstanceId()))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无需审批");
        // 指定审批人的任务仅本人可办；公共待办任一登录用户可签收办理
        Zssert.check(task.getAssigneePersonId() == null || Objects.equals(task.getAssigneePersonId(), operatorId),
                ResultCode.INVALID_PARAMS, "该任务不由您审批");

        if (param.getAction() == InstanceTask.Action.APPROVED) {
            // 办理人节点：先按字段权限校验并落库表单修改（非法值直接拒绝，不推进流程）
            applyFormData(task, instance, param.getFormData(), operator);
            ProcessRuntimeGateway.TaskPolicy policy = runtimeGateway.taskPolicy(
                    instance.getFlowableDefId(), task.getNodeId());
            // 会签（并行 / 顺序，全部同意）与「有加签人」的节点：未达通过阈值前只落办理记录，
            // 不办结引擎任务，其余审批人的待办保持有效；达到阈值时才办结并推进流程。
            // 驳回不分会签与或签：任一审批人驳回即终止流程（一票否决），走下面的驳回分支
            if (multiApprove(task, policy)) {
                assertApproveOrder(task, policy);
                assertSignOrder(task);
                if (!reachThreshold(task, policy)) {
                    markDone(task, InstanceTask.Action.APPROVED, param.getComment(), operator);
                    instanceService.syncCcs(instance, operator);
                    log.info("会签 / 加签未达通过阈值，暂不推进流程：instanceId={}, node={}, flowableTaskId={}",
                            instance.getId(), task.getNodeName(), task.getFlowableTaskId());
                    return approveResult(task);
                }
            }
            // 并发兜底：会签/或签可能已被其他审批人办结，给出明确提示而不是引擎异常
            Zssert.check(runtimeGateway.isTaskActive(task.getFlowableTaskId()),
                    ResultCode.INVALID_PARAMS,
                    "该审批任务已办结（可能由其他审批人处理），请刷新后查看最新进度");
            // 同意：签收（候选/公共任务）后办结，推进流程
            runtimeGateway.completeTask(task.getFlowableTaskId(), operatorId);
            // 同一引擎任务的其余候选待办随之失效
            taskSynchronizer.cancelSiblings(task, operator);
            markDone(task, InstanceTask.Action.APPROVED, param.getComment(), operator);
            // 推进到新节点：生成下一批待办（无人节点会自动通过，可能一次走完整个流程）
            boolean alive = runtimeGateway.isAlive(instance.getFlowableProcessInstanceId());
            if (alive) {
                instanceService.syncTasks(instance, operator);
                alive = runtimeGateway.isAlive(instance.getFlowableProcessInstanceId());
            }
            if (!alive) {
                // 实例已结束：自动驳回节点会写入 REFUSE 标记，其余按正常通过处理
                instanceService.finish(instance.getId(),
                        runtimeGateway.isAutoRefused(instance.getFlowableProcessInstanceId())
                                ? Instance.Status.REJECTED : Instance.Status.APPROVED,
                        operator);
            }
        } else {
            // 驳回：终止引擎流程实例，取消其余待办，实例置为已驳回
            String reason = "驳回：" + StringUtils.defaultString(param.getComment());
            runtimeGateway.deleteProcessInstance(instance.getFlowableProcessInstanceId(), reason);
            markDone(task, InstanceTask.Action.REJECTED, param.getComment(), operator);
            taskSynchronizer.cancelPending(instance.getId(), task.getId(), operator);
            instanceService.finish(instance.getId(), Instance.Status.REJECTED, operator);
        }

        // 流程推进 / 结束后补同步已流经抄送节点的抄送记录（幂等）
        instanceService.syncCcs(instance, operator);
        return approveResult(task);
    }

    /** 办理结果返回（回查任务最新状态，含实例摘要与字段权限）。 */
    private ProcessResult approveResult(InstanceTask task) {
        return ProcessResult.success(InstanceTaskService.ApproveDTO.builder()
                .task(taskDTO(task.getId(), true))
                .build());
    }

    /** 办理参数：action 为同意 / 驳回，与分发动作（ProcessContext.action）不是同一个概念。 */
    @Data
    public static class Param {
        /** 办理动作：APPROVED 同意 / REJECTED 驳回 */
        private InstanceTask.Action action;
        /** 审批意见（驳回时建议填写） */
        private String comment;
        /**
         * 办理人节点允许修改的表单字段值（字段编码 → 值）
         * @description 仅节点配置了 EDIT / REQUIRED 权限的字段生效，其余忽略；
         * 修改值合并进实例表单快照并写入流程变量，供后续条件分支使用
         */
        private Map<String, Object> formData;
    }
}
