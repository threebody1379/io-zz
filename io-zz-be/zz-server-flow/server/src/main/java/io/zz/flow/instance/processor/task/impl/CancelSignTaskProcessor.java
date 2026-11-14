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
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 撤回加签（任务动作）：撤回本节点尚未办理的加签待办（加签发起人或加签人本人可撤回）。
 * <p>
 * 只改业务记录状态（置为「已取消」），不动引擎任务；加签人已办理的记录不可撤回。
 * 撤回后节点通过口径随之回退：没有加签人时恢复按节点策略统计（或签一人办结即可）。
 */
@Slf4j
@Component
public class CancelSignTaskProcessor extends AbstractInstanceTaskProcessor {

    public CancelSignTaskProcessor(InstanceTaskService instanceTaskService,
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
        requireOperatorId(operator, "请先登录后再撤回加签");

        InstanceTask task = context.requireTask();
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结或已取消，无法撤回加签");

        List<Long> userIds = Optional.ofNullable(param.getUserIds()).orElse(List.of())
                .stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<InstanceTask> signs = filterCancellableSigns(
                approvalRecords(task), operator.getOperatorId(), userIds);
        Zssert.check(!signs.isEmpty(), ResultCode.INVALID_PARAMS,
                "没有可撤回的加签（加签人可能已办理）");

        List<Long> cancelledIds = new ArrayList<>();
        for (InstanceTask sign : signs) {
            // 加签人同时点同意时以先到者为准：带 status 条件更新，避免把已办理的记录改成已取消
            boolean cancelled = updateTask(sign.getId(), w -> w
                    .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                    .set(InstanceTask::getStatus, InstanceTask.Status.CANCELLED)
                    .set(InstanceTask::getComment,
                            cancelSignComment(sign.getAssigneeName(), param.getComment()))
                    .set(InstanceTask::getModifier, operator.getOperatorName())
                    .set(InstanceTask::getModifierId, operator.getOperatorId()));
            if (cancelled) {
                cancelledIds.add(sign.getId());
            }
        }
        Zssert.check(!cancelledIds.isEmpty(), ResultCode.INVALID_PARAMS, "加签人已办理，无法撤回");

        // 撤回后是否仍处于加签口径：决定节点按全员同意还是按节点策略统计
        boolean hasAddedSign = hasAddedSign(task);
        log.info("加签已撤回：instanceId={}, node={}, count={}, remainSign={}",
                task.getInstanceId(), task.getNodeName(), cancelledIds.size(), hasAddedSign);

        return ProcessResult.success(InstanceTaskService.CancelSignDTO.builder()
                .tasks(taskDTOs(cancelledIds))
                .hasAddedSign(hasAddedSign)
                .build());
    }

    /**
     * 可撤回的加签记录（纯函数，便于单测）
     *
     * @param records    同一引擎任务下的审批记录
     * @param operatorId 操作人
     * @param userIds    只撤指定加签人（为空则不限）
     * @description 加签人已办理的不可撤回；加签发起人与加签人本人各自可撤回自己的加签
     */
    static List<InstanceTask> filterCancellableSigns(List<InstanceTask> records, Long operatorId,
                                                     List<Long> userIds) {
        return records.stream()
                .filter(record -> record.getSignType() != null)
                .filter(record -> record.getStatus() == InstanceTask.Status.PENDING)
                .filter(record -> CollectionUtils.isEmpty(userIds)
                        || userIds.contains(record.getAssigneeId()))
                .filter(record -> Objects.equals(record.getSignFromId(), operatorId)
                        || Objects.equals(record.getAssigneeId(), operatorId))
                .toList();
    }

    /** 撤回加签参数 */
    @Data
    public static class Param {
        /** 只撤回指定加签人ID（为空则撤回全部可撤回的加签） */
        private List<Long> userIds;
        /** 撤回原因 */
        private String comment;
    }
}
