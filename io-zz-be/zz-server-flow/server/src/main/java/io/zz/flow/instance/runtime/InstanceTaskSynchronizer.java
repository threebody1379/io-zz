package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 审批任务同步器：把 Flowable 流程实例的当前活跃任务同步为待办记录。
 * <p>
 * 发起流程与每次审批后调用（按 flowableTaskId 幂等，已记录的任务跳过），
 * 保证流程推进到新节点时立即生成对应待办。审批人解析优先级：
 * 1. 指定成员（flowable:assignee）：生成一条待办，assignee 为该成员；
 * 2. 候选用户（flowable:candidateUsers）：每个候选用户各生成一条，任一人办理后其余取消；
 * 3. 候选组（flowable:candidateGroups）/ 未指定审批人：生成一条公共待办（assignee 为空），
 *    任一登录用户可签收办理（组成员解析依赖 uc 组织数据，本服务不维护）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceTaskSynchronizer {

    private final ProcessRuntimeGateway runtimeGateway;
    private final InstanceTaskMapper instanceTaskMapper;

    /**
     * 同步流程实例的活跃任务为待办记录。
     *
     * @param instance 流程实例（需带 id 与 flowableProcessInstanceId）
     * @param operator 操作人（待办记录的创建人）
     */
    public void syncPendingTasks(Instance instance, WebOperator operator) {
        List<Task> tasks = runtimeGateway.activeTasks(instance.getFlowableProcessInstanceId());
        if (CollectionUtils.isEmpty(tasks)) {
            return;
        }
        Set<String> recordedTaskIds = instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                        .eq(InstanceTask::getInstanceId, instance.getId())
                        .select(InstanceTask::getFlowableTaskId))
                .stream()
                .map(InstanceTask::getFlowableTaskId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        for (Task task : tasks) {
            if (recordedTaskIds.contains(task.getId())) {
                continue;
            }
            List<Long> assignees = resolveAssignees(task);
            if (assignees.isEmpty()) {
                insert(instance, task, null, operator);
                continue;
            }
            for (Long assigneeId : assignees) {
                insert(instance, task, assigneeId, operator);
            }
        }
    }

    /**
     * 解析任务审批人：assignee（单个）→ 候选用户（多个）→ 空列表（公共待办）。
     * <p>
     * Flowable 8 的 Task 不直接暴露候选用户，统一经网关的身份链接查询。
     */
    private List<Long> resolveAssignees(Task task) {
        if (StringUtils.isNotBlank(task.getAssignee())) {
            return List.of(parseUserId(task.getAssignee()))
                    .stream()
                    .filter(Objects::nonNull)
                    .toList();
        }
        return runtimeGateway.candidateUserIds(task.getId()).stream()
                .map(this::parseUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** 用户ID解析：非数字（表达式残留等）返回 null，按公共待办处理 */
    private Long parseUserId(String raw) {
        String value = StringUtils.trimToEmpty(raw);
        if (value.isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            log.warn("审批人[{}]无法解析为用户ID，按公共待办处理", value);
            return null;
        }
    }

    /** 生成一条待办记录（assigneeId 为空表示公共待办） */
    private void insert(Instance instance, Task task, Long assigneeId, WebOperator operator) {
        InstanceTask record = InstanceTask.builder()
                .instanceId(instance.getId())
                .nodeId(StringUtils.defaultString(task.getTaskDefinitionKey()))
                .nodeName(StringUtils.defaultString(task.getName()))
                .flowableTaskId(task.getId())
                .assigneeId(assigneeId)
                .status(InstanceTask.Status.PENDING)
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .modifier(operator.getOperatorName())
                .modifierId(operator.getOperatorId())
                .build();
        instanceTaskMapper.insert(record);
        log.info("待办记录已生成：instanceId={}, node={}, assignee={}",
                instance.getId(), record.getNodeName(), assigneeId);
    }

    /**
     * 取消同一引擎任务的其余候选待办（任一人办结即失效）。
     *
     * @param task     已办理的任务记录
     * @param operator 操作人
     */
    public void cancelSiblings(InstanceTask task, WebOperator operator) {
        int updated = instanceTaskMapper.update(null, Wrappers.<InstanceTask>lambdaUpdate()
                .eq(InstanceTask::getFlowableTaskId, task.getFlowableTaskId())
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .ne(InstanceTask::getId, task.getId())
                .set(InstanceTask::getStatus, InstanceTask.Status.CANCELLED)
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId()));
        if (updated > 0) {
            log.info("同任务的其余候选待办已取消：flowableTaskId={}, count={}", task.getFlowableTaskId(), updated);
        }
    }

    /**
     * 取消流程实例下全部未办理的待办（发起人撤销 / 驳回终止流程时调用）。
     *
     * @param instanceId   流程实例ID
     * @param excludeTaskId 保留的任务ID（当前办理中的任务由调用方单独更新），可为 null
     * @param operator      操作人
     */
    public void cancelPending(Long instanceId, Long excludeTaskId, WebOperator operator) {
        instanceTaskMapper.update(null, Wrappers.<InstanceTask>lambdaUpdate()
                .eq(InstanceTask::getInstanceId, instanceId)
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .ne(excludeTaskId != null, InstanceTask::getId, excludeTaskId)
                .set(InstanceTask::getStatus, InstanceTask.Status.CANCELLED)
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId()));
    }
}
