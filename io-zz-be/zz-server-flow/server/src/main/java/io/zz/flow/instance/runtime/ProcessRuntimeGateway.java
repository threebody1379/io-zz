package io.zz.flow.instance.runtime;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.FieldExtension;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.TaskWithFieldExtensions;
import org.flowable.engine.HistoryService;
import org.flowable.engine.IdentityService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.identitylink.api.IdentityLinkType;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Flowable 流程运行时网关：封装流程实例启动、任务查询/办理、实例终止。
 * <p>
 * 集中收口引擎调用，Service 层不直接依赖 Flowable API，便于统一处理：
 * 1. 发起人注入：{@code flowable:initiator="initiator"} 的 BPMN 依赖已认证人员ID，
 *    启动前设置 authenticatedUserId，并显式写入 initiator 变量兜底（${initiator} 表达式可用）；
 * 2. 任务办理：候选用户 / 公共任务在 Flowable 中未指定受理人，办理前先签收（claim）再办结，
 *    使历史任务带上实际办理人；委托（代办）中的任务先解除委托（resolveTask）再办结；
 * 3. 异常转换：引擎对象不存在（任务被处理、流程已结束）统一转为业务异常码。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProcessRuntimeGateway {

    /** BPMN 中发起人变量名（compiler 固定生成 flowable:initiator="initiator"） */
    private static final String INITIATOR_VARIABLE = "initiator";

    /** 自动节点结果变量名（compiler 中「自动驳回」终止结束事件写入） */
    private static final String AUTO_RESULT_VARIABLE = "wflowAutoResult";

    /** 自动驳回标记值 */
    private static final String AUTO_REFUSE = "REFUSE";

    /** 抄送人扩展字段名（compiler 中 cc 节点生成的 flowable:field name） */
    private static final String CC_USERS_FIELD = "ccUsers";

    /** 表单字段权限扩展字段名（compiler 中办理人节点生成的 flowable:field name） */
    private static final String FORM_PERMISSIONS_FIELD = "formPermissions";

    /** 审批策略扩展字段名（compiler 中审批节点生成的 flowable:field name，值为 JSON） */
    private static final String APPROVAL_POLICY_FIELD = "approvalPolicy";

    /** 流程定义解析缓存上限（LRU 淘汰，避免无界增长与整体清空时的缓存击穿） */
    private static final int DEFINITION_CACHE_LIMIT = 5000;

    /** BPMN 模型缓存：key = 流程定义ID（部署产物不可变，无需失效）。
     * 取模型含 XML 解析较贵，ccNodes / taskPolicy / formPermissions 三类解析统一收口到此，
     * 避免同一定义被反复拉取解析（如「我的待办」列表逐条待办都解析一次）。 */
    private final Cache<String, BpmnModel> bpmnModelCache = CacheBuilder.newBuilder()
            .maximumSize(DEFINITION_CACHE_LIMIT).build();

    /** 取流程定义 BPMN 模型（带缓存；部署产物不可变，缓存无需失效，解析 XML 的代价只付一次） */
    private BpmnModel cachedBpmnModel(String processDefinitionId) {
        if (StringUtils.isBlank(processDefinitionId)) {
            return null;
        }
        BpmnModel cached = bpmnModelCache.getIfPresent(processDefinitionId);
        if (cached != null) {
            return cached;
        }
        BpmnModel model = repositoryService.getBpmnModel(processDefinitionId);
        if (model != null) {
            bpmnModelCache.put(processDefinitionId, model);
        }
        return model;
    }

    /** 扩展元素本地名（flowable:field） */
    private static final String FIELD_ELEMENT = "field";

    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final IdentityService identityService;
    private final HistoryService historyService;
    private final RepositoryService repositoryService;

    /**
     * 启动流程实例。
     *
     * @param processDefinitionId 流程定义ID（模板 flowableDefId，指定版本，避免同编码多版本歧义）
     * @param businessKey         业务键（申请单号）
     * @param initiatorId         发起人ID（注入引擎认证用户 + initiator 变量）
     * @param variables           流程变量（表单数据快照，条件分支表达式依赖）
     */
    public ProcessInstance start(String processDefinitionId, String businessKey,
                                 Long initiatorId, Map<String, Object> variables) {
        Map<String, Object> vars = new HashMap<>(variables == null ? Map.of() : variables);
        // initiator 变量兜底：未登录上下文或引擎未回填时，${initiator} 表达式仍可解析
        vars.putIfAbsent(INITIATOR_VARIABLE, String.valueOf(initiatorId));
        identityService.setAuthenticatedUserId(String.valueOf(initiatorId));
        try {
            ProcessInstance instance = runtimeService.startProcessInstanceById(
                    processDefinitionId, businessKey, vars);
            log.info("流程实例已启动：processInstanceId={}, definitionId={}, businessKey={}",
                    instance.getId(), processDefinitionId, businessKey);
            return instance;
        } finally {
            // 传 null 清除线程上下文的认证用户，避免污染同一线程的后续请求
            identityService.setAuthenticatedUserId(null);
        }
    }

    /**
     * 查询流程实例当前活跃任务（含并行网关产生的多个任务）。
     */
    public List<Task> activeTasks(String processInstanceId) {
        return taskService.createTaskQuery().processInstanceId(processInstanceId).list();
    }

    /**
     * 查询任务的候选人员ID（flowable:candidateUsers 产生的身份链接）。
     * <p>
     * Flowable 8 的 Task 接口不再直接暴露候选用户，统一经身份链接查询；
     * 审批人规则（部门主管/系统角色等）在 BPMN 中编译为 candidateUsers 表达式，
     * 由 {@link WflowAssigneeExpression} 运行期向 iam 解析，因此最终仍落到身份链接上，无需解析候选组。
     */
    public List<String> candidatePersonIds(String taskId) {
        return taskService.getIdentityLinksForTask(taskId).stream()
                .filter(link -> IdentityLinkType.CANDIDATE.equals(link.getType()))
                .map(IdentityLink::getUserId)
                .filter(StringUtils::isNotBlank)
                .toList();
    }

    /**
     * 流程实例是否仍在运行（结束后运行时表中无对应执行实例）。
     */
    public boolean isAlive(String processInstanceId) {
        return runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .count() > 0;
    }

    /**
     * 办理任务（同意）：未指定受理人的任务先签收给办理人，再办结推进流程。
     *
     * @param flowableTaskId Flowable 任务ID
     * @param operatorId     办理人ID（签收目标）
     */
    public void completeTask(String flowableTaskId, Long operatorId) {
        Task task = taskService.createTaskQuery().taskId(flowableTaskId).singleResult();
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "审批任务不存在或流程已结束，请刷新后重试");
        if (DelegationState.PENDING.equals(task.getDelegationState())) {
            // 委托（代办）中的任务引擎不允许直接办结，必须先解除委托（assignee 回到委托人）；
            // 解除后再签收给实际办理人，引擎历史的受理人仍是真正办理的人，owner 保留委托人
            taskService.resolveTask(flowableTaskId);
            if (operatorId != null) {
                taskService.setAssignee(flowableTaskId, String.valueOf(operatorId));
            }
        } else if (task.getAssignee() == null && operatorId != null) {
            taskService.claim(flowableTaskId, String.valueOf(operatorId));
        }
        taskService.complete(flowableTaskId);
    }

    /**
     * 委托（代办）：把任务委托给他人办理。
     * <p>
     * 引擎语义：owner 记录委托人，assignee 改为代办人，delegationState 置为 PENDING；
     * 代办人办结前需 {@code resolveTask}（见 {@link #completeTask}）。链式委托保留最初的委托人，
     * 公共待办（无受理人）也能委托——此时显式写 owner，避免 Flowable 把 owner 置空。
     *
     * @param flowableTaskId Flowable 任务ID
     * @param fromPersonId     委托人ID
     * @param toPersonId       代办人ID
     * @return 任务已不存在（并发办结 / 流程结束）时返回 false
     */
    public boolean delegateTask(String flowableTaskId, Long fromPersonId, Long toPersonId) {
        if (StringUtils.isBlank(flowableTaskId) || toPersonId == null) {
            return false;
        }
        Task task = taskService.createTaskQuery().taskId(flowableTaskId).singleResult();
        if (task == null) {
            log.warn("委托待办失败：任务不存在或流程已结束，flowableTaskId={}", flowableTaskId);
            return false;
        }
        String owner = StringUtils.isNotBlank(task.getOwner())
                ? task.getOwner()
                : (fromPersonId == null ? null : String.valueOf(fromPersonId));
        if (StringUtils.isNotBlank(owner)) {
            taskService.setOwner(flowableTaskId, owner);
        }
        taskService.delegateTask(flowableTaskId, String.valueOf(toPersonId));
        return true;
    }

    /**
     * 解除委托（代办人退回 / 委托人收回）：assignee 回到委托人，任务重新由委托人办理。
     *
     * @param flowableTaskId Flowable 任务ID
     * @param ownerPersonId        业务侧记录的委托人ID（引擎 owner 缺失时兜底回填受理人）
     * @return 任务不存在或当前不在委托状态时返回 false
     */
    public boolean resolveDelegation(String flowableTaskId, Long ownerPersonId) {
        if (StringUtils.isBlank(flowableTaskId)) {
            return false;
        }
        Task task = taskService.createTaskQuery().taskId(flowableTaskId).singleResult();
        if (task == null || !DelegationState.PENDING.equals(task.getDelegationState())) {
            return false;
        }
        taskService.resolveTask(flowableTaskId);
        // 引擎 owner 缺失（历史数据）时按业务侧委托人回填，避免任务变成无人负责的公共待办
        if (StringUtils.isBlank(task.getOwner()) && ownerPersonId != null) {
            taskService.setAssignee(flowableTaskId, String.valueOf(ownerPersonId));
        }
        return true;
    }

    /**
     * 待办当前是否处于委托（代办）状态。
     *
     * @param flowableTaskId Flowable 任务ID
     */
    public boolean isDelegated(String flowableTaskId) {
        if (StringUtils.isBlank(flowableTaskId)) {
            return false;
        }
        Task task = taskService.createTaskQuery().taskId(flowableTaskId).singleResult();
        return task != null && DelegationState.PENDING.equals(task.getDelegationState());
    }

    /**
     * 转交待办受理人（审批人主动转交）
     * <p>
     * 指定人任务直接改受理人；候选任务（会签 / 角色成员）替换候选人身份链接，
     * 保证「按候选人重新对齐待办」不会把目标人当成非候选人取消。
     *
     * @param flowableTaskId Flowable 任务ID
     * @param fromPersonId     转出人ID（候选任务用于移除原候选人）
     * @param toPersonId       目标受理人ID
     * @return 任务已不存在（并发办结 / 流程结束）时返回 false
     */
    public boolean transferTask(String flowableTaskId, Long fromPersonId, Long toPersonId) {
        if (StringUtils.isBlank(flowableTaskId) || toPersonId == null) {
            return false;
        }
        Task task = taskService.createTaskQuery().taskId(flowableTaskId).singleResult();
        if (task == null) {
            log.warn("转交待办失败：任务不存在或流程已结束，flowableTaskId={}", flowableTaskId);
            return false;
        }
        String target = String.valueOf(toPersonId);
        if (StringUtils.isNotBlank(task.getAssignee())) {
            taskService.setAssignee(flowableTaskId, target);
            return true;
        }
        if (fromPersonId != null) {
            taskService.deleteCandidateUser(flowableTaskId, String.valueOf(fromPersonId));
        }
        taskService.addCandidateUser(flowableTaskId, target);
        return true;
    }

    /**
     * 引擎任务是否仍可办理
     *
     * @param flowableTaskId Flowable 任务ID
     * @return 任务已办结 / 流程已结束时返回 false（用于并发场景的友好提示）
     */
    public boolean isTaskActive(String flowableTaskId) {
        return StringUtils.isNotBlank(flowableTaskId)
                && taskService.createTaskQuery().taskId(flowableTaskId).count() > 0;
    }

    /**
     * 转派任务受理人（审批人为空时按策略转交指定人员）。
     *
     * @param flowableTaskId Flowable 任务ID
     * @param personId         目标受理人ID
     * @return 任务已不存在（并发办结 / 流程已结束）时返回 false，调用方不应再回填待办受理人
     */
    public boolean assignTask(String flowableTaskId, Long personId) {
        if (StringUtils.isBlank(flowableTaskId) || personId == null) {
            return false;
        }
        Task task = taskService.createTaskQuery().taskId(flowableTaskId).singleResult();
        if (task == null) {
            log.warn("转派任务失败：任务不存在或流程已结束，flowableTaskId={}", flowableTaskId);
            return false;
        }
        taskService.setAssignee(flowableTaskId, String.valueOf(personId));
        return true;
    }

    /**
     * 终止流程实例（驳回 / 撤销）：级联删除运行时执行与任务，历史记录保留供追溯。
     *
     * @param processInstanceId 流程实例ID
     * @param reason            终止原因（写入历史流程实例的删除原因）
     */
    public void deleteProcessInstance(String processInstanceId, String reason) {
        runtimeService.deleteProcessInstance(processInstanceId, reason);
    }

    /**
     * 流程是否因「自动驳回」节点终止。
     * <p>
     * 「自动驳回」编译为终止结束事件，结束前写入历史变量 {@code wflowAutoResult=REFUSE}；
     * 实例已结束时通过历史变量区分「自动驳回」与「正常走完（自动通过）」。
     *
     * @param processInstanceId 流程实例ID
     */
    public boolean isAutoRefused(String processInstanceId) {
        if (StringUtils.isBlank(processInstanceId)) {
            return false;
        }
        HistoricVariableInstance variable = historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstanceId)
                .variableName(AUTO_RESULT_VARIABLE)
                .singleResult();
        return variable != null && AUTO_REFUSE.equals(String.valueOf(variable.getValue()));
    }

    /**
     * 查询流程定义中的抄送节点。
     * <p>
     * 设计器把抄送人写入 cc 节点（serviceTask）的 {@code flowable:field name="ccUsers"}，
     * 这里按实例发起时使用的定义版本解析，保证与已部署产物一致。
     *
     * @param processDefinitionId 流程定义ID
     * @return 抄送节点（无抄送节点返回空集合）
     */
    public List<CcNode> ccNodes(String processDefinitionId) {
        if (StringUtils.isBlank(processDefinitionId)) {
            return List.of();
        }
        BpmnModel model = cachedBpmnModel(processDefinitionId);
        if (model == null || model.getMainProcess() == null) {
            return List.of();
        }
        List<CcNode> nodes = new ArrayList<>();
        for (FlowElement element : model.getMainProcess().getFlowElements()) {
            if (!(element instanceof TaskWithFieldExtensions task)
                    || CollectionUtils.isEmpty(task.getFieldExtensions())) {
                continue;
            }
            task.getFieldExtensions().stream()
                    .filter(field -> CC_USERS_FIELD.equals(field.getFieldName()))
                    .map(FieldExtension::getStringValue)
                    .filter(StringUtils::isNotBlank)
                    .findFirst()
                    .ifPresent(ccUsers -> nodes.add(new CcNode(element.getId(), element.getName(), ccUsers)));
        }
        return List.copyOf(nodes);
    }

    /**
     * 节点表单字段权限（办理人节点：BPMN userTask 的 flowable:field name=formPermissions，值为 JSON）。
     *
     * @param processDefinitionId 流程定义ID（实例的 flowableDefId）
     * @param activityId          节点ID（InstanceTask.nodeId，即 TaskDefinitionKey）
     * @return 字段编码 → EDIT/REQUIRED/HIDDEN（READONLY 为默认值，BPMN 中不落）；未配置返回空 Map
     */
    public Map<String, String> formPermissions(String processDefinitionId, String activityId) {
        if (StringUtils.isBlank(processDefinitionId) || StringUtils.isBlank(activityId)) {
            return Map.of();
        }
        BpmnModel model = cachedBpmnModel(processDefinitionId);
        if (model == null) {
            return Map.of();
        }
        return formPermissionsOf(model.getFlowElement(activityId));
    }

    /**
     * 从节点扩展元素解析字段权限。
     * <p>
     * 注意：UserTask 不是 {@link TaskWithFieldExtensions}，其 {@code flowable:field} 会被解析为
     * 通用扩展元素（{@code <extensionElements><flowable:field name="formPermissions" stringValue="..."/>}），
     * 因此这里按扩展元素读取，而不是 {@code getFieldExtensions()}。
     */
    static Map<String, String> formPermissionsOf(FlowElement element) {
        String json = extensionFieldValue(element, FORM_PERMISSIONS_FIELD);
        if (json == null) {
            return Map.of();
        }
        Map<String, String> permissions = new LinkedHashMap<>();
        JsonUtil.toMap(json).forEach((code, permission) -> {
            if (StringUtils.isNotBlank(code) && permission != null) {
                permissions.put(code, String.valueOf(permission));
            }
        });
        return permissions;
    }

    /**
     * 节点审批策略（userTask 的 {@code flowable:field name="approvalPolicy"}，值为 JSON）。
     * <p>
     * 会签方式 / 审批签字 / 审批人为空 / 同人处理 / 审批限时，由设计器按「非默认项才落库」写入，
     * 运行期缺省按 或签 / 无需签字 / 自动通过 / 本人审批 / 不限时 执行。
     *
     * @param processDefinitionId 流程定义ID（实例的 flowableDefId）
     * @param activityId          节点ID（InstanceTask.nodeId，即 TaskDefinitionKey）
     * @return 节点策略；未配置或解析失败返回空策略（各项按默认值）
     */
    public TaskPolicy taskPolicy(String processDefinitionId, String activityId) {
        if (StringUtils.isBlank(processDefinitionId) || StringUtils.isBlank(activityId)) {
            return TaskPolicy.empty();
        }
        BpmnModel model = cachedBpmnModel(processDefinitionId);
        if (model == null) {
            return TaskPolicy.empty();
        }
        return taskPolicyOf(model.getFlowElement(activityId));
    }

    /** 从节点扩展元素解析审批策略（未配置 / 解析失败按默认策略，避免坏配置阻断流程） */
    static TaskPolicy taskPolicyOf(FlowElement element) {
        String json = extensionFieldValue(element, APPROVAL_POLICY_FIELD);
        if (json == null) {
            return TaskPolicy.empty();
        }
        try {
            TaskPolicy policy = JsonUtil.toObject(json, TaskPolicy.class);
            return policy == null ? TaskPolicy.empty() : policy;
        } catch (Exception e) {
            log.warn("节点审批策略解析失败，按默认策略执行：{}", json, e);
            return TaskPolicy.empty();
        }
    }

    /** 读取节点扩展元素中指定名称的 flowable:field 值（不存在返回 null） */
    private static String extensionFieldValue(FlowElement element, String fieldName) {
        // 没有扩展元素的普通节点 getExtensionElements() 可能为 null（如未配置任何 flowable:field 的 userTask）
        if (element == null || element.getExtensionElements() == null) {
            return null;
        }
        List<ExtensionElement> fields = element.getExtensionElements().get(FIELD_ELEMENT);
        if (CollectionUtils.isEmpty(fields)) {
            return null;
        }
        return fields.stream()
                .filter(field -> fieldName.equals(field.getAttributeValue(null, "name")))
                .map(field -> field.getAttributeValue(null, "stringValue"))
                .filter(StringUtils::isNotBlank)
                .findFirst()
                .orElse(null);
    }

    /**
     * 写入流程变量（办理人修改后的表单字段，供后续条件分支表达式使用）。
     */
    public void setVariables(String processInstanceId, Map<String, Object> variables) {
        if (StringUtils.isBlank(processInstanceId) || CollectionUtils.isEmpty(variables)) {
            return;
        }
        runtimeService.setVariables(processInstanceId, variables);
    }

    /**
     * 查询流程实例已执行完成的节点ID集合（抄送按「已流经」判定，未到达的分支不抄送）。
     */
    public Set<String> finishedActivityIds(String processInstanceId) {
        if (StringUtils.isBlank(processInstanceId)) {
            return Set.of();
        }
        return historyService.createHistoricActivityInstanceQuery()
                .processInstanceId(processInstanceId)
                // 引擎侧先过滤未完成活动，避免把整条历史拉回 JVM 再筛
                .finished()
                .list().stream()
                .filter(activity -> activity.getEndTime() != null)
                .map(HistoricActivityInstance::getActivityId)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());
    }

    /**
     * 抄送节点（BPMN 中带 ccUsers 扩展字段的节点）。
     *
     * @param nodeId   节点ID（BPMN 元素ID）
     * @param nodeName 节点名称
     * @param ccUsers  抄送人ID串（逗号分隔）
     */
    public record CcNode(String nodeId, String nodeName, String ccUsers) {
    }

    /**
     * 节点审批策略（userTask 的 {@code flowable:field name="approvalPolicy"}，JSON）。
     * <p>
     * 只包含非默认项，缺省值即当前执行语义：或签 / 无需签字 / 审批人为空自动通过 / 本人审批 / 不限时。
     * 各配置项的运行时行为：
     * <ul>
     * <li>taskMode：AND 并行会签 / NEXT 顺序会签（按审批记录累计通过人数，全部同意才办结；驳回一票否决）</li>
     * <li>noUserHandler：TO_NEXT 自动通过 / TO_REFUSE 自动驳回 / TO_ADMIN 公共待办 / TO_USER 转交</li>
     * <li>timeout：TO_PASS 超时自动通过 / TO_REFUSE 超时自动驳回 / NOTIFY 催办（暂不发送）</li>
     * </ul>
     */
    @Data
    public static class TaskPolicy {

        public static final String OR = "OR";
        public static final String AND = "AND";
        public static final String NEXT = "NEXT";

        public static final String TO_NEXT = "TO_NEXT";
        public static final String TO_REFUSE = "TO_REFUSE";
        public static final String TO_ADMIN = "TO_ADMIN";
        public static final String TO_USER = "TO_USER";

        public static final String TO_PASS = "TO_PASS";
        public static final String NOTIFY = "NOTIFY";

        public static final String TO_SELF = "TO_SELF";
        public static final String TO_LEADER = "TO_LEADER";
        public static final String TO_SKIP = "TO_SKIP";

        /** 会签方式（与设计器一致，JSON 为对象：{type}） */
        private TaskMode taskMode;

        /** 审批同意是否需要签字（当前仅落库，不做强制校验） */
        private Boolean needSign;

        /** 审批人为空时的处理 */
        private NoUserHandler noUserHandler;

        /** 审批人与发起人相同时的处理 */
        private SameRoot sameRoot;

        /** 审批限时 */
        private Timeout timeout;

        /** 空策略：各项按默认值执行 */
        public static TaskPolicy empty() {
            return new TaskPolicy();
        }

        /** 会签方式（缺省或签） */
        public String taskMode() {
            return taskMode == null || StringUtils.isBlank(taskMode.getType()) ? OR : taskMode.getType();
        }

        /** 审批同意是否需要签字（缺省不需要；当前仅落库，不做强制校验） */
        public boolean needSign() {
            return Boolean.TRUE.equals(needSign);
        }

        /** 是否需要会签累计（或签一人办结即推进） */
        public boolean multiApprove() {
            String mode = taskMode();
            return AND.equals(mode) || NEXT.equals(mode);
        }

        /**
         * 会签通过阈值：total 个审批人中需要同意的人数
         * <p>
         * 会签为「全部同意」，不提供比例阈值；任一审批人驳回即终止流程（一票否决）。
         */
        public int threshold(int total) {
            if (total <= 0) {
                return 1;
            }
            return switch (taskMode()) {
                case AND, NEXT -> total;
                default -> 1;
            };
        }

        /** 审批人为空时的处理方式（缺省自动通过） */
        public String noUserType() {
            return noUserHandler == null || StringUtils.isBlank(noUserHandler.getType())
                    ? TO_NEXT : noUserHandler.getType();
        }

        /** 审批人为空时转交的人ID串（TO_USER） */
        public String noUserAssigned() {
            return noUserHandler == null ? null : noUserHandler.getAssigned();
        }

        /** 审批人与发起人相同时的处理（缺省本人审批） */
        public String sameRootType() {
            return sameRoot == null || StringUtils.isBlank(sameRoot.getType())
                    ? TO_SELF : sameRoot.getType();
        }

        /** 审批限时（未开启返回 null） */
        public Timeout effectiveTimeout() {
            return timeout != null && Boolean.TRUE.equals(timeout.getEnable()) ? timeout : null;
        }

        /** 会签方式配置 */
        @Data
        public static class TaskMode {
            /** AND 并行会签 / NEXT 顺序会签 / OR 或签 */
            private String type;
        }

        /** 审批人为空时的处理配置 */
        @Data
        public static class NoUserHandler {
            /** 转交人ID串（type=TO_USER，逗号分隔） */
            private String assigned;
            /** TO_NEXT / TO_REFUSE / TO_ADMIN / TO_USER */
            private String type;
        }

        /** 审批人与发起人相同时的处理配置 */
        @Data
        public static class SameRoot {
            /** TO_SELF / TO_LEADER / TO_SKIP */
            private String type;
        }

        /** 审批限时配置 */
        @Data
        public static class Timeout {
            /** 是否开启 */
            private Boolean enable;
            /** 时长数值 */
            private Integer time;
            /** 时长单位：M 分钟 / H 小时 / D 天 */
            private String timeUnit;
            /** 超时动作：TO_PASS / TO_REFUSE / NOTIFY */
            private String type;

            /**
             * 超时截止时间
             *
             * @param start 起算时间（待办创建时间）
             * @return 截止时间；起算时间为空返回 null
             */
            public LocalDateTime deadlineOf(LocalDateTime start) {
                if (start == null) {
                    return null;
                }
                int amount = time == null || time <= 0 ? 1 : time;
                String unit = StringUtils.defaultIfBlank(timeUnit, "M");
                return switch (unit) {
                    case "D" -> start.plusDays(amount);
                    case "H" -> start.plusHours(amount);
                    default -> start.plusMinutes(amount);
                };
            }
        }
    }
}
