package io.zz.flow.instance.runtime;

import io.zz.flow.template.service.WorkGroupService;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.mdm.org.MdmOrgApi;
import io.zz.iam.permission.RoleApi;
import io.zz.mdm.person.PersonApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.engine.delegate.DelegateExecution;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 审批人表达式 Bean
 * <p>
 * BPMN 中由设计器编译为 UEL 表达式引用（Bean 名称见 {@link #BEAN_NAME}）：
 * <ul>
 *     <li>部门主管：{@code ${wflowAssignee.deptLeader(execution, level, emptySkip)}} → assignee</li>
 *     <li>逐级部门主管：{@code ${wflowAssignee.deptLeaders(execution, level, toEnd)}} → candidateUsers</li>
 *     <li>指定部门主管：{@code ${wflowAssignee.deptLeadersOf(execution, 'deptIds')}} → candidateUsers</li>
 *     <li>系统角色：{@code ${wflowAssignee.usersOfRoles(execution, 'roleIds')}} → candidateUsers</li>
 *     <li>工作组：{@code ${wflowAssignee.usersOfGroups(execution, 'groupIds')}} → candidateUsers</li>
 * </ul>
 * 账号与角色成员由 iam-server 维护，人员 / 组织由 mdm-server 维护，
 * 本服务通过 {@link PersonResolver} / {@link MdmOrgApi} / {@link RoleApi} 远程解析；
 * 工作组由本服务 {@link WorkGroupService} 自行维护。解析失败（含远程不可用）统一降级为空，
 * 任务按「公共待办」处理，不阻断流程流转。
 */
@Slf4j
@Component(WflowAssigneeExpression.BEAN_NAME)
@RequiredArgsConstructor
public class WflowAssigneeExpression {

    /**
     * BPMN 表达式中的 Bean 名称（需与设计器 model-adapter 的 ASSIGNEE_BEAN 保持一致）
     */
    public static final String BEAN_NAME = "wflowAssignee";

    /**
     * 发起人变量名（startEvent 的 flowable:initiator，启动时亦显式写入）
     */
    private static final String INITIATOR_VARIABLE = "initiator";

    private final PersonResolver personResolver;
    private final MdmOrgApi mdmOrgApi;
    private final RoleApi roleApi;
    private final WorkGroupService workGroupService;

    /**
     * 部门主管：发起人向上第 level 级部门的主管
     *
     * @param execution 流程执行实例（UEL 内置变量 execution）
     * @param level     目标层级：1=直属部门，2=上一级部门…
     * @param emptySkip 目标部门未设置主管时是否继续向上查找
     * @return 主管人员ID；未找到返回 null（任务无受理人，按公共待办处理）
     */
    public String deptLeader(DelegateExecution execution, Integer level, Boolean emptySkip) {
        Long initiator = initiatorOf(execution);
        if (initiator == null) {
            log.warn("审批人规则[部门主管]解析跳过：流程变量 {} 缺失或非法", INITIATOR_VARIABLE);
            return null;
        }
        List<MdmOrgApi.OrgVO> chain = ancestorChain(initiator);
        if (chain.isEmpty()) {
            return null;
        }
        int targetIndex = Math.min(resolveLevel(level), chain.size()) - 1;
        for (int i = targetIndex; i < chain.size(); i++) {
            MdmOrgApi.UserVO leader = chain.get(i).getLeader();
            if (leader != null && leader.getId() != null) {
                Long personId = personResolver.personIdByAccountId(leader.getId());
                if (personId != null) {
                    return String.valueOf(personId);
                }
            }
            if (!Boolean.TRUE.equals(emptySkip)) {
                return null;
            }
        }
        return null;
    }

    /**
     * 逐级部门主管：从直属部门（或第 level 级）向上逐级收集主管
     *
     * @param execution 流程执行实例
     * @param level     收集终点层级（toEnd=true 时忽略，一路到顶级）
     * @param toEnd     是否一路收集到顶级部门
     * @return 逗号分隔的主管人员ID（candidateUsers）；未找到返回 null
     */
    public String deptLeaders(DelegateExecution execution, Integer level, Boolean toEnd) {
        Long initiator = initiatorOf(execution);
        if (initiator == null) {
            log.warn("审批人规则[逐级部门主管]解析跳过：流程变量 {} 缺失或非法", INITIATOR_VARIABLE);
            return null;
        }
        List<MdmOrgApi.OrgVO> chain = ancestorChain(initiator);
        if (chain.isEmpty()) {
            return null;
        }
        // toEnd=true 时忽略 level，一路收集到顶级部门
        int endIndex = Boolean.TRUE.equals(toEnd)
                ? chain.size()
                : Math.min(resolveLevel(level), chain.size());
        List<Long> leaderAccountIds = chain.subList(0, endIndex).stream()
                .map(MdmOrgApi.OrgVO::getLeader)
                .filter(Objects::nonNull)
                .map(MdmOrgApi.UserVO::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return join(personResolver.orderedPersonIds(leaderAccountIds));
    }

    /**
     * 指定部门主管
     *
     * @param execution 流程执行实例
     * @param deptIds   部门ID串（逗号分隔）
     * @return 逗号分隔的主管人员ID（candidateUsers）；未找到返回 null
     */
    public String deptLeadersOf(DelegateExecution execution, String deptIds) {
        Set<Long> orgIds = TreeUtils.pathToIds(deptIds);
        if (orgIds.isEmpty()) {
            log.warn("审批人规则[指定部门主管]解析跳过：未配置部门");
            return null;
        }
        // 直接复用 org/list 查询部门，取 leader_id 后自行去重
        List<MdmOrgApi.OrgVO> orgs = resolve("指定部门主管", () -> mdmOrgApi.list(
                MdmOrgApi.ListReq.builder().ids(orgIds).limitSize(orgIds.size()).build()));
        List<Long> leaderAccountIds = orgs.stream()
                .map(MdmOrgApi.OrgVO::getLeaderId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return join(personResolver.orderedPersonIds(leaderAccountIds));
    }

    /**
     * 系统角色成员（含子角色成员）
     *
     * @param execution 流程执行实例
     * @param roleIds   角色ID串（逗号分隔）
     * @return 逗号分隔的人员ID（candidateUsers）；未找到返回 null
     */
    public String usersOfRoles(DelegateExecution execution, String roleIds) {
        Set<Long> ids = TreeUtils.pathToIds(roleIds);
        if (ids.isEmpty()) {
            log.warn("审批人规则[系统角色]解析跳过：未配置角色");
            return null;
        }
        // 直接复用 role/list（needAccounts=true）查角色成员，取人员ID后自行去重
        List<RoleApi.RoleVO> roles = resolve("系统角色", () -> roleApi.list(
                RoleApi.ListByIdsReq.builder().ids(ids).needAccounts(true).build()));
        List<Long> accountIds = roles.stream()
                .flatMap(role -> Optional.ofNullable(role.getAccounts()).orElse(List.of()).stream())
                .map(RoleApi.AccountVO::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return join(personResolver.orderedPersonIds(accountIds));
    }

    /**
     * 工作组成员
     * <p>
     * 工作组由 flow 模块自行维护（flow_work_group / flow_work_group_member），
     * 只取启用状态的组；组不存在/已禁用/无成员时降级为空（公共待办）。
     *
     * @param execution 流程执行实例
     * @param groupIds  工作组ID串（逗号分隔）
     * @return 逗号分隔的人员ID（candidateUsers）；未找到返回 null
     */
    public String usersOfGroups(DelegateExecution execution, String groupIds) {
        Set<Long> ids = TreeUtils.pathToIds(groupIds);
        if (ids.isEmpty()) {
            log.warn("审批人规则[工作组]解析跳过：未配置工作组");
            return null;
        }
        List<Long> users = resolve("工作组", () -> workGroupService.memberPersonIds(ids));
        return join(users);
    }

    /**
     * 发起人所属部门向上到顶级的链路（下标 0=直属部门，末位=顶级部门）
     * <p>
     * 先按用户查 orgId，再经 /org/tree（ASCENDANT + needLeader）取祖先链与部门主管。
     */
    private List<MdmOrgApi.OrgVO> ancestorChain(Long personId) {
        PersonApi.PersonVO person = resolve("部门主管", () -> {
            PersonApi.PersonVO found = personResolver.person(personId);
            return found == null ? List.of() : List.of(found);
        }).stream().findFirst().orElse(null);
        Long orgId = personResolver.firstOrgId(person);
        if (orgId == null) {
            log.warn("审批人规则[部门主管]解析跳过：人员[{}]未归属部门", personId);
            return List.of();
        }
        List<MdmOrgApi.OrgVO> tree = resolve("部门主管", () -> mdmOrgApi.tree(
                MdmOrgApi.TreeReq.builder()
                        .rootId(orgId)
                        .direction(TreeDirectionEnum.ASCENDANT)
                        .needLeader(true)
                        .build()));
        List<MdmOrgApi.OrgVO> flat = TreeUtils.flatTree(tree);
        // 树为「顶级 → 直属部门」，反转后下标 0 为直属部门
        Collections.reverse(flat);
        return flat;
    }

    /**
     * 层级参数归一：至少第 1 级（直属部门）
     */
    private static int resolveLevel(Integer level) {
        return level == null || level < 1 ? 1 : level;
    }

    /**
     * 解析发起人人员ID（流程变量 initiator）
     */
    private Long initiatorOf(DelegateExecution execution) {
        Object value = execution.getVariable(INITIATOR_VARIABLE);
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 远程解析执行人，异常降级为空（任务按公共待办处理）
     */
    private <T> List<T> resolve(String rule, Supplier<List<T>> supplier) {
        try {
            List<T> ids = supplier.get();
            return ids == null ? List.of() : ids;
        } catch (Exception e) {
            log.warn("审批人规则[{}]解析失败，任务按公共待办处理：{}", rule, e.getMessage(), e);
            return List.of();
        }
    }

    /**
     * 人员ID列表 → candidateUsers 表达式结果（逗号分隔）
     */
    private static String join(List<Long> ids) {
        // 先过滤 null，StringUtils.join 会把 null 元素拼成 "null"
        String joined = StringUtils.join(ids.stream().filter(Objects::nonNull).toList(), ",");
        return StringUtils.isBlank(joined) ? null : joined;
    }
}
