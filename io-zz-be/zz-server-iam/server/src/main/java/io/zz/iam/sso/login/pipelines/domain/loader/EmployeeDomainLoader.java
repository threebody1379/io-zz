package io.zz.iam.sso.login.pipelines.domain.loader;

import io.zz.mdm.org.MdmOrgApi;
import io.zz.mdm.person.PersonApi;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.context.ZzEmployee;
import io.zz.iam.IamResultCode;
import io.zz.iam.account.service.AccountService;
import io.zz.iam.permission.entity.Role;
import io.zz.iam.sso.login.LoadDomainProvider;
import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.LoginPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 企业内部员工（EMPLOYEE）领域加载：
 * 按账号 domainId 查询 PersonApi 取得人员、组织，并基于角色计算数据范围，
 * 一次性装配 {@link ZzEmployee} 到 LoginContext。
 * 主数据不写入账号本体，姓名放 LoginContext.nickName，组织/数据范围放 domainData。
 * <p>后续会员等领域新增对应 loader 即可，无需改动登录流水线。
 */
@Component
@RequiredArgsConstructor
public class EmployeeDomainLoader implements LoadDomainProvider<LoginParam> {

    private final PersonApi personApi;
    private final MdmOrgApi mdmOrgApi;
    private final AccountService accountService;

    private Set<Long> allowOrgIds(DataScopeEnum dataScope, Long orgId, List<Role> roles) {
        return switch (dataScope) {
            case ALL -> mdmOrgApi.list(MdmOrgApi.ListReq.builder()
                            .status(EnableEnum.ENABLE)
                            .limitSize(10000)
                            .build()).stream()
                    .map(MdmOrgApi.OrgVO::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            case ORG -> orgId == null ? Set.of() : Set.of(orgId);
            case ORG_AND_CHILD -> {
                if (orgId == null) {
                    yield Set.of();
                }
                List<MdmOrgApi.OrgVO> tree = mdmOrgApi.tree(MdmOrgApi.TreeReq.builder()
                        .rootId(orgId)
                        .status(EnableEnum.ENABLE)
                        .build());
                yield TreeUtils.flatTree(tree).stream()
                        .map(MdmOrgApi.OrgVO::getId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
            }
            case CUSTOM -> roles.stream()
                    .filter(role -> role.getDataScope() == DataScopeEnum.CUSTOM)
                    .flatMap(role -> Optional.ofNullable(role.getDataScopeOrgIds()).orElse(List.of()).stream())
                    .collect(Collectors.toSet());
            case SELF -> Set.of();
        };
    }

    @Override
    public DomainType domainType() {
        return DomainType.EMPLOYEE;
    }

    @Override
    public void load(LoginPipeline.LoginContext<LoginParam> context) {
        AccountService.AccountDTO account = context.getAccount();
        PersonApi.PersonVO person = findPerson(account.getDomainId());
        context.setNickName(person == null ? null : person.getName());

        // 角色属于账号本体，补查后挂回 account；组织 / 岗位等主数据不再写入 AccountDTO
        List<Role> roles = loadRoles(account.getId());
        account.setRoles(roles);

        PersonApi.OrgVO firstOrg = person == null || CollectionUtils.isEmpty(person.getOrgs())
                ? null : person.getOrgs().getFirst();
        Long orgId = firstOrg == null ? null : firstOrg.getId();
        String orgName = firstOrg == null ? null : firstOrg.getName();
        context.setDomainData(JsonUtil.toMap(JsonUtil.toJsonString(
                buildEmployee(orgId, orgName, roles))));
    }

    private PersonApi.PersonVO findPerson(Long domainId) {
        if (domainId == null) {
            return null;
        }
        return personApi.list(PersonApi.ListReq.builder()
                        .ids(Collections.singleton(domainId))
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
    }

    private List<Role> loadRoles(Long accountId) {
        AccountService.AccountDTO withRoles = accountService.list(AccountService.ListReq.builder()
                        .id(accountId)
                        .needRoles(true)
                        .build()).stream().findFirst()
                .orElseThrow(IamResultCode.ACCOUNT_NOT_FOUND::toException);
        List<Role> roles = withRoles.getRoles();
        if (CollectionUtils.isEmpty(roles)) {
            throw IamResultCode.ACCOUNT_NO_ROLE.toException();
        }
        return roles;
    }

    private ZzEmployee buildEmployee(Long orgId, String orgName, List<Role> roles) {
        // 取所有角色中权限最宽（priority 最小）者作为数据范围
        DataScopeEnum dataScope = roles.stream()
                .map(Role::getDataScope)
                .filter(Objects::nonNull)
                .min(Comparator.comparing(DataScopeEnum::getPriority))
                .orElse(DataScopeEnum.SELF);

        return ZzEmployee.builder()
                .dataScope(dataScope)
                .orgId(orgId)
                .orgName(orgName)
                .allowOrgIds(allowOrgIds(dataScope, orgId, roles))
                .build();
    }
}
