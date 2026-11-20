package io.zz.flow.instance.processor.task;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.iam.account.AccountApi;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 审批任务动作处理器基类：统一任务表写入、办理留痕、会签口径与用户查询。
 * <p>
 * 任务表所有写操作收敛到本类的 {@link #insertTask} / {@link #updateTask}，二者统一调用
 * {@link InstanceTaskService#upsert}：子类只声明本次要回写的字段，操作人 / 修改人 / 事件发送
 * 都由服务的标准 upsert 负责，任何任务变更都会在数据落库后发出变更事件。
 * 实例侧写入一律走 {@link InstanceService} 的内部编排方法（表单回写用 {@code upsert} 做局部更新，
 * 只传 id + 合并后的完整快照）。
 * 会签阈值、加签顺序、字段权限等审批口径也只在这里维护，避免各动作各写一套。
 */
public abstract class AbstractInstanceTaskProcessor implements InstanceTaskProcessor {

    protected final InstanceTaskService instanceTaskService;
    protected final InstanceService instanceService;
    protected final InstanceTaskMapper instanceTaskMapper;
    protected final ProcessRuntimeGateway runtimeGateway;
    protected final InstanceTaskSynchronizer taskSynchronizer;
    protected final AccountApi userApi;

    protected AbstractInstanceTaskProcessor(InstanceTaskService instanceTaskService,
                                            InstanceService instanceService,
                                            InstanceTaskMapper instanceTaskMapper,
                                            ProcessRuntimeGateway runtimeGateway,
                                            InstanceTaskSynchronizer taskSynchronizer,
                                            AccountApi userApi) {
        this.instanceTaskService = instanceTaskService;
        this.instanceService = instanceService;
        this.instanceTaskMapper = instanceTaskMapper;
        this.runtimeGateway = runtimeGateway;
        this.taskSynchronizer = taskSynchronizer;
        this.userApi = userApi;
    }

    /** 写操作必须已登录：动作自己给出业务化的提示语。 */
    protected Long requireOperatorId(WebOperator operator, String msg) {
        Zssert.checkNonNull(operator.getOperatorId(), msg);
        return operator.getOperatorId();
    }

    // ===== 统一写入口 =====

    /** 新增待办：走标准 upsert，由服务补创建 / 修改人并发事件，返回带自增 id 的记录。 */
    protected InstanceTask insertTask(InstanceTask record, WebOperator operator) {
        instanceTaskService.upsert(InstanceTaskService.UpsertReq.builder()
                .task(record)
                .operator(operator)
                .build());
        return record;
    }

    /**
     * 按 ID 回写任务字段：patch 里可带额外的 CAS 条件（如 status = PENDING），
     * 返回是否命中记录，避免并发下把已办理的记录改回待办；写入与事件发送都由 upsert 统一负责，
     * 修改人由服务补齐，patch 不需要再 set modifier / modifierId。
     */
    protected boolean updateTask(Long id, WebOperator operator,
                                 Consumer<LambdaUpdateWrapper<InstanceTask>> patch) {
        return instanceTaskService.upsert(InstanceTaskService.UpsertReq.builder()
                        .task(InstanceTask.builder().id(id).build())
                        .operator(operator)
                        .patch(patch)
                        .build())
                .isChanged();
    }

    // ===== 查询 =====

    /** 回查动作后的单个待办（needInstance=true 时同时装配实例摘要与字段权限）。 */
    protected InstanceTaskService.InstanceTaskDTO taskDTO(Long id, boolean needInstance) {
        return instanceTaskService.list(InstanceTaskService.ListReq.builder()
                        .id(id)
                        .needInstance(needInstance)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    /** 批量回查动作产生的待办（加签 / 撤回加签）。 */
    protected List<InstanceTaskService.InstanceTaskDTO> taskDTOs(Collection<Long> ids) {
        return instanceTaskService.list(InstanceTaskService.ListReq.builder()
                .ids(new HashSet<>(ids))
                .limitSize(200)
                .build());
    }

    /** 按 ID 查实例（查不到返回 null，由动作自己决定错误码与提示语）。 */
    protected InstanceService.InstanceDTO instanceOf(Long instanceId) {
        return instanceService.list(InstanceService.ListReq.builder()
                        .id(instanceId)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElse(null);
    }

    /** 实例的全部待办（超时处理用，按 ID 保证办理顺序）。 */
    protected List<InstanceTask> pendingTasks(Long instanceId) {
        return instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getInstanceId, instanceId)
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .orderByAsc(InstanceTask::getId));
    }

    /**
     * 同一引擎任务的审批记录（已取消的不计入会签统计）。
     * <p>
     * 一个 Flowable 任务对应多条候选待办记录，会签按这些记录的办理情况累计。
     */
    protected List<InstanceTask> approvalRecords(InstanceTask task) {
        return instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getFlowableTaskId, task.getFlowableTaskId())
                .ne(InstanceTask::getStatus, InstanceTask.Status.CANCELLED));
    }

    /** 同一引擎任务下是否已有该用户的有效记录（会签去重） */
    protected boolean hasApprovalRecord(String flowableTaskId, Long assigneeId) {
        if (StringUtils.isBlank(flowableTaskId) || assigneeId == null) {
            return false;
        }
        return instanceTaskMapper.selectCount(Wrappers.<InstanceTask>lambdaQuery()
                .eq(InstanceTask::getFlowableTaskId, flowableTaskId)
                .eq(InstanceTask::getAssigneeId, assigneeId)
                .ne(InstanceTask::getStatus, InstanceTask.Status.CANCELLED)) > 0;
    }

    /** 当前引擎任务是否有加签人（加签记录含已办结的，保证阈值前后口径一致） */
    protected boolean hasAddedSign(InstanceTask task) {
        return approvalRecords(task).stream().anyMatch(record -> record.getSignType() != null);
    }

    /**
     * 是否需要全员同意才办结引擎任务：会签节点，或当前任务已被加签。
     * <p>
     * 加签的意义就是追加必审人员，因此或签节点一旦加签也按会签口径统计，否则一人办结即绕过加签人。
     */
    protected boolean multiApprove(InstanceTask task, ProcessRuntimeGateway.TaskPolicy policy) {
        return policy.multiApprove() || hasAddedSign(task);
    }

    /**
     * 本次同意后是否达到会签通过阈值
     *
     * @description 当前任务尚未 markDone，通过人数需 +1 后再与阈值比较；
     * 会签（并行 / 顺序）阈值为全部审批人，或签为 1 人；有加签人时一律为全部审批人
     */
    protected boolean reachThreshold(InstanceTask task, ProcessRuntimeGateway.TaskPolicy policy) {
        List<InstanceTask> records = approvalRecords(task);
        long approved = records.stream()
                .filter(record -> record.getStatus() == InstanceTask.Status.DONE
                        && record.getAction() == InstanceTask.Action.APPROVED)
                .count();
        int threshold = records.stream().anyMatch(record -> record.getSignType() != null)
                ? records.size()
                : policy.threshold(records.size());
        return approved + 1 >= threshold;
    }

    /**
     * 顺序会签：是否为当前轮到的待办
     *
     * @description 只比较同一引擎任务下的记录，避免与并行分支上的其他待办互相干扰，
     * 用于限制超时自动处理只能作用于「轮到的人」
     */
    protected boolean isApproveTurn(InstanceTask task, List<InstanceTask> pendings) {
        return pendings.stream()
                .filter(item -> StringUtils.equals(item.getFlowableTaskId(), task.getFlowableTaskId()))
                .allMatch(item -> item.getId() >= task.getId());
    }

    /** 顺序会签：前序审批人尚未办理时不允许越序同意 */
    protected void assertApproveOrder(InstanceTask task, ProcessRuntimeGateway.TaskPolicy policy) {
        // 加签人由业务层追加，不在引擎审批人队列里，顺序由 assertSignOrder 单独约束
        if (task.getSignType() != null
                || !ProcessRuntimeGateway.TaskPolicy.NEXT.equals(policy.taskMode())) {
            return;
        }
        boolean earlierPending = approvalRecords(task).stream()
                .anyMatch(record -> record.getSignType() == null
                        && record.getStatus() == InstanceTask.Status.PENDING
                        && record.getId() < task.getId());
        Zssert.check(!earlierPending, ResultCode.INVALID_PARAMS, "顺序会签：请等待前序审批人办理");
    }

    /**
     * 加签顺序校验：前加签人未办前本人不能先办，本人未办前后加签人不能先办。
     * <p>
     * 并行加签不做限制；前 / 后加签混用时顺序为「前加签 → 本人 → 后加签」，不会互相卡死。
     */
    protected void assertSignOrder(InstanceTask task) {
        List<InstanceTask> pendings = approvalRecords(task).stream()
                .filter(record -> record.getStatus() == InstanceTask.Status.PENDING)
                .filter(record -> !Objects.equals(record.getId(), task.getId()))
                .toList();
        if (pendings.isEmpty()) {
            return;
        }
        InstanceTask.SignType signType = task.getSignType();
        if (signType != InstanceTask.SignType.BEFORE) {
            boolean beforePending = pendings.stream()
                    .anyMatch(record -> record.getSignType() == InstanceTask.SignType.BEFORE);
            Zssert.check(!beforePending, ResultCode.INVALID_PARAMS, "前加签人员尚未办理，请等待其审批");
        }
        if (signType == InstanceTask.SignType.AFTER) {
            boolean originPending = pendings.stream()
                    .anyMatch(record -> record.getSignType() != InstanceTask.SignType.AFTER);
            Zssert.check(!originPending, ResultCode.INVALID_PARAMS, "请等待原审批人办理后再审批");
        }
    }

    // ===== 办理留痕 =====

    /**
     * 预校验「本人未办结待办」：统一「已登录 + 任务 PENDING + 本人受理 + 实例运行中」四件套，
     * 避免各动作重复书写且口径不一致（例如漏掉实例 RUNNING 校验）。
     *
     * @param task       待校验的待办（调用方已通过 {@code context.requireTask()} 取得）
     * @param operator   当前操作人
     * @param actionName 动作中文名（用于拼装提示语，如「转交」「委托」「加签」）
     */
    protected void assertOwnedPendingTask(InstanceTask task, WebOperator operator, String actionName) {
        requireOperatorId(operator, "请先登录后再" + actionName);
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法" + actionName);
        Zssert.check(task.getAssigneeId() != null,
                ResultCode.INVALID_PARAMS, "公共待办请先签收后再" + actionName);
        Zssert.check(task.getAssigneeId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能" + actionName + "自己的待办");
        InstanceService.InstanceDTO instance = instanceOf(task.getInstanceId());
        Zssert.check(instance != null && instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无法" + actionName);
    }

    /**
     * 记录本次办理：状态置为已办理并回填动作/意见/办理时间。
     * <p>
     * 公共待办办理时同步回填实际办理人（引擎签收后历史任务也指向该用户）。
     * 带 {@code eq(status, PENDING)} 的 CAS 条件：并发下若记录已被他人取消/办结，
     * 不会把它错误地改回 DONE，破坏状态机（与 cancelOne 同口径）。
     */
    protected void markDone(InstanceTask task, InstanceTask.Action action, String comment, WebOperator operator) {
        updateTask(task.getId(), operator, w -> w
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .set(InstanceTask::getStatus, InstanceTask.Status.DONE)
                .set(InstanceTask::getAction, action)
                .set(InstanceTask::getComment, StringUtils.defaultString(comment))
                .set(InstanceTask::getDealTime, LocalDateTime.now())
                .set(InstanceTask::getAssigneeId,
                        task.getAssigneeId() != null ? task.getAssigneeId() : operator.getOperatorId())
                .set(InstanceTask::getAssigneeName,
                        task.getAssigneeName() != null ? task.getAssigneeName() : operator.getOperatorName()));
    }

    /**
     * 原地改派待办受理人
     * @description 不新增记录：会签按「同一任务下非取消记录」统计通过人数，新增会让分母多一条；
     * 顺序会签按记录ID 判定轮次，新增会让被转交人排到队尾。转交原因写入审批意见，修改人记录转出人
     */
    protected void applyTransfer(InstanceTask task, Long targetUserId, String targetName,
                                 String comment, WebOperator operator) {
        updateTask(task.getId(), operator, w -> w
                .set(InstanceTask::getAssigneeId, targetUserId)
                .set(InstanceTask::getAssigneeName, targetName)
                .set(InstanceTask::getComment, handoverComment("转交给", targetName, comment)));
    }

    /** 归属变更留痕：动作 + 目标人 + 说明（转交 / 委托 / 解除委托共用） */
    protected String handoverComment(String action, String targetName, String comment) {
        return action + " " + targetName
                + (StringUtils.isBlank(comment) ? "" : "：" + comment.trim());
    }

    /** 撤回加签留痕：被撤回的加签人 + 原因 */
    protected String cancelSignComment(String targetName, String comment) {
        String prefix = "撤回加签：" + StringUtils.defaultIfBlank(targetName, "未知用户");
        return StringUtils.isBlank(comment) ? prefix : prefix + "，" + comment.trim();
    }

    // ===== 表单字段权限 =====

    /**
     * 办理人节点：按节点字段权限应用表单修改。
     * <p>
     * 1. 仅 EDIT / REQUIRED 字段可写，只读 / 隐藏 / 未配置字段一律忽略；
     * 2. REQUIRED 字段（本次提交值或原值）不能为空；
     * 3. 修改值合并进实例表单快照，并写入流程变量，供后续条件分支表达式使用。
     */
    protected void applyFormData(InstanceTask task, InstanceService.InstanceDTO instance,
                                 Map<String, Object> formData, WebOperator operator) {
        Map<String, String> permissions = runtimeGateway.formPermissions(
                instance.getFlowableDefId(), task.getNodeId());
        // 非办理人节点（未配置字段权限）：不允许修改表单
        if (permissions.isEmpty()) {
            return;
        }
        Map<String, Object> current = Optional.ofNullable(instance.getFormData())
                .map(HashMap::new)
                .orElseGet(HashMap::new);

        Map<String, Object> changed = new HashMap<>();
        if (formData != null) {
            formData.forEach((code, value) -> {
                String permission = permissions.get(code);
                if ("EDIT".equals(permission) || "REQUIRED".equals(permission)) {
                    changed.put(code, value);
                }
            });
        }

        // 必填校验：本次未提交的字段取原值
        permissions.forEach((code, permission) -> {
            if (!"REQUIRED".equals(permission)) {
                return;
            }
            Object value = changed.containsKey(code) ? changed.get(code) : current.get(code);
            Zssert.check(!isEmptyFormValue(value), ResultCode.INVALID_PARAMS,
                    "表单字段「" + code + "」为必填项");
        });

        if (changed.isEmpty()) {
            return;
        }
        current.putAll(changed);
        // 表单快照是 JSON 列，必须写合并后的完整 current（只写 changed 会冲掉其余字段）；
        // upsert 只带 id + formData，做局部更新，流程变量仍只写本次变更的字段
        instanceService.upsert(InstanceService.UpsertReq.builder()
                .instance(Instance.builder()
                        .id(instance.getId())
                        .formData(current)
                        .build())
                .operator(operator)
                .build());
        runtimeGateway.setVariables(instance.getFlowableProcessInstanceId(), changed);
    }

    /** 表单值是否为空（null / 空白字符串 / 空集合 / 空对象） */
    protected boolean isEmptyFormValue(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence text) {
            return StringUtils.isBlank(text);
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        return false;
    }

    // ===== 用户档案 =====

    /** 按 ID 查单个用户（转交 / 委托的目标人校验） */
    protected AccountApi.AccountVO fetchUser(Long userId) {
        if (userId == null) {
            return null;
        }
        return userApi.list(AccountApi.ListByIdsReq.builder().ids(Set.of(userId)).build())
                .stream().findFirst().orElse(null);
    }

    /** 按 ID 批量查用户显示名（昵称优先，其次登录名；查不到的人不会出现在结果中） */
    protected Map<Long, String> userNames(List<Long> userIds) {
        if (CollectionUtils.isEmpty(userIds)) {
            return Map.of();
        }
        return userApi.list(AccountApi.ListByIdsReq.builder().ids(new HashSet<>(userIds)).build())
                .stream()
                .filter(user -> user.getId() != null)
                .collect(Collectors.toMap(AccountApi.AccountVO::getId, this::displayName));
    }

    /** 用户显示名：昵称 → 登录名 → ID，保证非空（姓名要落库） */
    protected String displayName(AccountApi.AccountVO user) {
        return StringUtils.defaultIfBlank(
                StringUtils.defaultIfBlank(user.getNickName(), user.getAccountName()),
                String.valueOf(user.getId()));
    }
}
