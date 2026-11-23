package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.task.api.Task;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
 *    任一登录用户可签收办理（组成员解析依赖 iam 组织数据，本服务不维护）。
 * <p>
 * 未指定审批人的待办随后由 {@link #applyNoUserPolicy} 按节点 approvalPolicy.noUserHandler 处理
 * （自动通过 / 自动驳回 / 转交 / 保留公共待办），避免无人可办导致流程停留。
 * <p>
 * 所有写操作走 {@link InstanceTaskService#upsert}（含批量取消：先查出待取消记录再逐条 upsert），
 * 与 processor 共用同一套操作人填充与变更事件发送口径；Mapper 只用于查询。
 */
@Slf4j
@Component
public class InstanceTaskSynchronizer {

    private final ProcessRuntimeGateway runtimeGateway;
    private final InstanceTaskMapper instanceTaskMapper;
    private final InstanceTaskService instanceTaskService;

    /**
     * {@code InstanceServiceImpl} 依赖本同步器，而 {@code InstanceTaskServiceImpl} 又依赖
     * {@code InstanceService}；这里用 {@link Lazy} 延迟解析任务服务，避免构造期循环依赖。
     */
    public InstanceTaskSynchronizer(ProcessRuntimeGateway runtimeGateway,
                                    InstanceTaskMapper instanceTaskMapper,
                                    @Lazy InstanceTaskService instanceTaskService) {
        this.runtimeGateway = runtimeGateway;
        this.instanceTaskMapper = instanceTaskMapper;
        this.instanceTaskService = instanceTaskService;
    }

    /**
     * 同步流程实例的活跃任务为待办记录。
     *
     * @param instance 流程实例（需带 id 与 flowableProcessInstanceId）
     * @param operator 操作人（待办记录的创建人）
     * @return 是否实际新增了待办记录（供调用方判断本轮是否有进展、做空转早停）
     */
    public boolean syncPendingTasks(Instance instance, WebOperator operator) {
        List<Task> tasks = runtimeGateway.activeTasks(instance.getFlowableProcessInstanceId());
        if (CollectionUtils.isEmpty(tasks)) {
            return false;
        }
        Set<String> activeTaskIds = tasks.stream()
                .map(Task::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (activeTaskIds.isEmpty()) {
            return false;
        }
        // 只回查本轮活跃任务涉及的历史记录：流程节点多时不再把整条实例的待办全量拉回 JVM
        List<InstanceTask> recorded = instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getInstanceId, instance.getId())
                .in(InstanceTask::getFlowableTaskId, activeTaskIds)
                .select(InstanceTask::getFlowableTaskId, InstanceTask::getAssigneePersonId));
        Set<String> recordedTaskIds = recorded.stream()
                .map(InstanceTask::getFlowableTaskId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        // (引擎任务, 受理人) 精确键：并发重放时防止同一个人被重复插入
        Set<String> recordedKeys = recorded.stream()
                .map(record -> assigneeKey(record.getFlowableTaskId(), record.getAssigneePersonId()))
                .collect(Collectors.toCollection(HashSet::new));

        boolean inserted = false;
        for (Task task : tasks) {
            if (recordedTaskIds.contains(task.getId())) {
                continue;
            }
            List<Long> assignees = resolveAssignees(task);
            if (assignees.isEmpty()) {
                if (recordedKeys.add(assigneeKey(task.getId(), null))) {
                    insert(instance, task, null, operator);
                    inserted = true;
                }
                continue;
            }
            for (Long assigneePersonId : assignees) {
                if (recordedKeys.add(assigneeKey(task.getId(), assigneePersonId))) {
                    insert(instance, task, assigneePersonId, operator);
                    inserted = true;
                }
            }
        }
        return inserted;
    }

    /**
     * 解析任务审批人：assignee（单个）→ 候选用户（多个）→ 空列表（公共待办）。
     * <p>
     * Flowable 8 的 Task 不直接暴露候选用户，统一经网关的身份链接查询。
     */
    private List<Long> resolveAssignees(Task task) {
        if (StringUtils.isNotBlank(task.getAssignee())) {
            return List.of(parsePersonId(task.getAssignee()))
                    .stream()
                    .filter(Objects::nonNull)
                    .toList();
        }
        return runtimeGateway.candidatePersonIds(task.getId()).stream()
                .map(this::parsePersonId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** 人员ID解析：非数字（表达式残留等）返回 null，按公共待办处理 */
    private Long parsePersonId(String raw) {
        String value = StringUtils.trimToEmpty(raw);
        if (value.isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            log.warn("审批人[{}]无法解析为人员ID，按公共待办处理", value);
            return null;
        }
    }

    /** 生成一条待办记录（assigneePersonId 为空表示公共待办）；创建 / 修改人与事件由 upsert 统一负责 */
    private void insert(Instance instance, Task task, Long assigneePersonId, WebOperator operator) {
        InstanceTask record = InstanceTask.builder()
                .instanceId(instance.getId())
                .nodeId(StringUtils.defaultString(task.getTaskDefinitionKey()))
                .nodeName(StringUtils.defaultString(task.getName()))
                .flowableTaskId(task.getId())
                .assigneePersonId(assigneePersonId)
                .status(InstanceTask.Status.PENDING)
                .build();
        instanceTaskService.upsert(InstanceTaskService.UpsertReq.builder()
                .task(record)
                .operator(operator)
                .build());
        log.info("待办记录已生成：instanceId={}, node={}, assignee={}",
                instance.getId(), record.getNodeName(), assigneePersonId);
    }

    /**
     * 取消同一引擎任务的其余候选待办（任一人办结即失效）。
     *
     * @param task     已办理的任务记录
     * @param operator 操作人
     */
    public void cancelSiblings(InstanceTask task, WebOperator operator) {
        List<InstanceTask> siblings = instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getFlowableTaskId, task.getFlowableTaskId())
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .ne(InstanceTask::getId, task.getId()));
        int updated = 0;
        for (InstanceTask sibling : siblings) {
            if (cancelOne(sibling.getId(), operator)) {
                updated++;
            }
        }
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
        List<InstanceTask> pendings = instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getInstanceId, instanceId)
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .ne(excludeTaskId != null, InstanceTask::getId, excludeTaskId));
        pendings.forEach(record -> cancelOne(record.getId(), operator));
    }

    /** 逐条取消：带 status=PENDING 的 CAS 条件，并发办理过的记录不会被覆盖 */
    private boolean cancelOne(Long taskId, WebOperator operator) {
        return instanceTaskService.upsert(InstanceTaskService.UpsertReq.builder()
                        .task(InstanceTask.builder().id(taskId).build())
                        .operator(operator)
                        .patch(w -> w.eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                                .set(InstanceTask::getStatus, InstanceTask.Status.CANCELLED))
                        .build())
                .isChanged();
    }

    /**
     * 按引擎当前候选人重新对齐待办（组织变动补偿）
     * <p>
     * 待办在节点到达时按当时的解析结果一次性生成，组织调整（换主管、角色增减成员）后不会自动跟随。
     * 本方法把「仍是候选人但缺待办」的人补建、把「已不是候选人且未办理」的待办取消；
     * 已办结记录保持不变，公共待办（无受理人）不参与对齐，引擎任务已结束的节点整体跳过；
     * 加签记录（sign_type 非空）是业务层追加的必审人，不在引擎候选人中，同样不参与对齐。
     *
     * @param instance 流程实例（需带 id 与 flowableProcessInstanceId）
     * @param operator 操作人
     * @return 发生变更的待办数
     */
    public int reconcilePendingAssignees(Instance instance, WebOperator operator) {
        List<Task> tasks = runtimeGateway.activeTasks(instance.getFlowableProcessInstanceId());
        if (CollectionUtils.isEmpty(tasks)) {
            return 0;
        }
        Map<String, List<Long>> expected = new HashMap<>();
        for (Task task : tasks) {
            expected.put(task.getId(), resolveAssignees(task));
        }
        List<InstanceTask> records = instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getInstanceId, instance.getId())
                .isNotNull(InstanceTask::getFlowableTaskId));
        if (CollectionUtils.isEmpty(records)) {
            return 0;
        }
        // 已存在可用记录（已办结 / 仍是候选人的待办），用于避免重复补建
        Set<String> existing = new HashSet<>();
        int changed = 0;
        for (InstanceTask record : records) {
            Long assigneePersonId = record.getAssigneePersonId();
            List<Long> candidates = expected.get(record.getFlowableTaskId());
            if (assigneePersonId == null || candidates == null) {
                // 公共待办不参与对齐；引擎任务已结束的节点由办结/取消流程处理
                continue;
            }
            // 加签人是业务层追加的必审人，不是引擎候选人，参与对齐会被误取消
            if (record.getSignType() != null) {
                continue;
            }
            String key = assigneeKey(record.getFlowableTaskId(), assigneePersonId);
            boolean stillCandidate = candidates.contains(assigneePersonId);
            if (record.getStatus() == InstanceTask.Status.DONE) {
                existing.add(key);
                continue;
            }
            if (stillCandidate && record.getStatus() == InstanceTask.Status.CANCELLED) {
                updateStatus(record.getId(), InstanceTask.Status.PENDING, operator);
                changed++;
            } else if (!stillCandidate && record.getStatus() == InstanceTask.Status.PENDING) {
                updateStatus(record.getId(), InstanceTask.Status.CANCELLED, operator);
                changed++;
                continue;
            }
            if (stillCandidate) {
                existing.add(key);
            }
        }
        for (Task task : tasks) {
            for (Long assigneePersonId : expected.getOrDefault(task.getId(), List.of())) {
                if (!existing.contains(assigneeKey(task.getId(), assigneePersonId))) {
                    insert(instance, task, assigneePersonId, operator);
                    changed++;
                }
            }
        }
        if (changed > 0) {
            log.info("待办已按候选人重新对齐：instanceId={}, changed={}", instance.getId(), changed);
        }
        return changed;
    }

    /** 待办唯一键：引擎任务 + 受理人 */
    private String assigneeKey(String flowableTaskId, Long assigneePersonId) {
        return StringUtils.defaultString(flowableTaskId) + ':' + assigneePersonId;
    }

    /** 变更待办状态（对齐 / 取消） */
    private void updateStatus(Long taskId, InstanceTask.Status status, WebOperator operator) {
        instanceTaskService.upsert(InstanceTaskService.UpsertReq.builder()
                .task(InstanceTask.builder().id(taskId).status(status).build())
                .operator(operator)
                .build());
    }

    /**
     * 应用「审批人为空」策略（节点 approvalPolicy.noUserHandler）。
     * <p>
     * 审批人表达式（部门主管 / 角色等）在运行期可能解析不出人，此时任务没有受理人也没有候选人，
     * 若一律落公共待办会长期无人处理。按节点配置处理：
     * <ul>
     * <li>TO_NEXT（默认）：自动通过，办结引擎任务后流程继续推进；</li>
     * <li>TO_REFUSE：终止引擎流程实例，终态由调用方回填（避免与实例服务循环依赖）；</li>
     * <li>TO_ADMIN：保留为公共待办，任一登录用户可签收；</li>
     * <li>TO_USER：转交给配置的指定人员。</li>
     * </ul>
     * 仅处理「无受理人」的待办，已指定审批人的待办不受影响。
     *
     * @param instance 流程实例（需带 id / flowableDefId / flowableProcessInstanceId）
     * @param operator 操作人（自动处理留痕的创建人）
     * @return 执行结果：无需处理 / 有节点被自动办结 / 已按策略驳回
     */
    public NoUserOutcome applyNoUserPolicy(Instance instance, WebOperator operator) {
        List<InstanceTask> pendings = instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getInstanceId, instance.getId())
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .isNull(InstanceTask::getAssigneePersonId)
                .orderByAsc(InstanceTask::getId));
        if (CollectionUtils.isEmpty(pendings)) {
            return NoUserOutcome.NONE;
        }
        boolean progressed = false;
        for (InstanceTask pending : pendings) {
            if (StringUtils.isBlank(pending.getFlowableTaskId())) {
                continue;
            }
            ProcessRuntimeGateway.TaskPolicy policy =
                    runtimeGateway.taskPolicy(instance.getFlowableDefId(), pending.getNodeId());
            String noUserType = policy.noUserType();
            if (ProcessRuntimeGateway.TaskPolicy.TO_ADMIN.equals(noUserType)) {
                // 公共待办：保持原样
                continue;
            }
            if (ProcessRuntimeGateway.TaskPolicy.TO_USER.equals(noUserType)) {
                assignToConfiguredUser(pending, policy, operator);
                continue;
            }
            if (ProcessRuntimeGateway.TaskPolicy.TO_REFUSE.equals(noUserType)) {
                runtimeGateway.deleteProcessInstance(instance.getFlowableProcessInstanceId(),
                        "审批人为空自动驳回");
                markDone(pending, InstanceTask.Action.REJECTED, "审批人为空自动驳回", operator);
                return NoUserOutcome.REFUSED;
            }
            // 默认 TO_NEXT：无人可办即自动通过，流程推进到下一节点
            if (completeQuietly(pending.getFlowableTaskId())) {
                markDone(pending, InstanceTask.Action.APPROVED, "审批人为空自动通过", operator);
                progressed = true;
            }
        }
        return progressed ? NoUserOutcome.PROGRESSED : NoUserOutcome.NONE;
    }

    /** 按策略把无人任务转交给配置的指定人员（未配置则退化为公共待办） */
    private void assignToConfiguredUser(InstanceTask pending, ProcessRuntimeGateway.TaskPolicy policy,
                                        WebOperator operator) {
        Long personId = firstPersonId(policy.noUserAssigned());
        if (personId == null) {
            log.warn("审批人为空策略[转交指定人员]未配置有效人员，退化为公共待办：node={}", pending.getNodeName());
            return;
        }
        // 引擎任务已被办结时不再回填受理人，避免产生指向已消失任务的待办
        if (!runtimeGateway.assignTask(pending.getFlowableTaskId(), personId)) {
            return;
        }
        instanceTaskService.upsert(InstanceTaskService.UpsertReq.builder()
                .task(InstanceTask.builder().id(pending.getId()).assigneePersonId(personId).build())
                .operator(operator)
                .build());
    }

    /** 逗号串中的第一个合法人员ID */
    private Long firstPersonId(String ids) {
        return Arrays.stream(StringUtils.defaultString(ids).split(","))
                .map(StringUtils::trimToEmpty)
                .filter(StringUtils::isNotBlank)
                .map(this::parsePersonId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /**
     * 办结引擎任务（自动通过）
     *
     * @return 任务已不存在（并发办理 / 分支已结束）时返回 false
     */
    private boolean completeQuietly(String flowableTaskId) {
        try {
            runtimeGateway.completeTask(flowableTaskId, null);
            return true;
        } catch (Exception e) {
            log.warn("无人节点自动通过失败（任务可能已办结）：flowableTaskId={}", flowableTaskId, e);
            return false;
        }
    }

    /** 待办记录置为已办理（自动通过 / 自动驳回留痕） */
    private void markDone(InstanceTask task, InstanceTask.Action action, String comment, WebOperator operator) {
        instanceTaskService.upsert(InstanceTaskService.UpsertReq.builder()
                .task(InstanceTask.builder()
                        .id(task.getId())
                        .status(InstanceTask.Status.DONE)
                        .action(action)
                        .comment(comment)
                        .dealTime(LocalDateTime.now())
                        .build())
                .operator(operator)
                .build());
    }

    /** 「审批人为空」策略的执行结果 */
    public enum NoUserOutcome {
        /** 无需处理（公共待办 / 已转交 / 未配置策略） */
        NONE,
        /** 有节点被自动通过，流程可能已推进到新节点 */
        PROGRESSED,
        /** 已按策略驳回，调用方需回填实例终态 */
        REFUSED,
    }
}
