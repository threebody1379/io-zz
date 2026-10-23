package io.zz.flow.instance.runtime;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.engine.IdentityService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.identitylink.api.IdentityLinkType;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final IdentityService identityService;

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
}
