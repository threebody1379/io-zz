package io.zz.flow.instance.runtime;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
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
import org.flowable.task.api.Task;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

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
 * 1. 发起人注入：{@code flowable:initiator="initiator"} 的 BPMN 依赖已认证用户ID，
 *    启动前设置 authenticatedUserId，并显式写入 initiator 变量兜底（${initiator} 表达式可用）；
 * 2. 任务办理：候选用户 / 公共任务在 Flowable 中未指定受理人，办理前先签收（claim）再办结，
 *    使历史任务带上实际办理人；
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
     * 查询任务的候选用户ID（flowable:candidateUsers 产生的身份链接）。
     * <p>
     * Flowable 8 的 Task 接口不再直接暴露候选用户，统一经身份链接查询；
     * 审批人规则（部门主管/系统角色等）在 BPMN 中编译为 candidateUsers 表达式，
     * 由 {@link WflowAssigneeExpression} 运行期向 uc 解析，因此最终仍落到身份链接上，无需解析候选组。
     */
    public List<String> candidateUserIds(String taskId) {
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
        if (task.getAssignee() == null && operatorId != null) {
            taskService.claim(flowableTaskId, String.valueOf(operatorId));
        }
        taskService.complete(flowableTaskId);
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
        BpmnModel model = repositoryService.getBpmnModel(processDefinitionId);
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
        return nodes;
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
        BpmnModel model = repositoryService.getBpmnModel(processDefinitionId);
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
        if (element == null) {
            return Map.of();
        }
        List<ExtensionElement> fields = element.getExtensionElements().get(FIELD_ELEMENT);
        if (CollectionUtils.isEmpty(fields)) {
            return Map.of();
        }
        return fields.stream()
                .filter(field -> FORM_PERMISSIONS_FIELD.equals(field.getAttributeValue(null, "name")))
                .map(field -> field.getAttributeValue(null, "stringValue"))
                .filter(StringUtils::isNotBlank)
                .findFirst()
                .map(json -> {
                    Map<String, String> permissions = new LinkedHashMap<>();
                    JsonUtil.toMap(json).forEach((code, permission) -> {
                        if (StringUtils.isNotBlank(code) && permission != null) {
                            permissions.put(code, String.valueOf(permission));
                        }
                    });
                    return permissions;
                })
                .orElseGet(Map::of);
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
}
