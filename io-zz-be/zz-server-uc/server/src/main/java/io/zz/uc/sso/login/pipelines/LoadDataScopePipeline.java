package io.zz.uc.sso.login.pipelines;

import io.zz.mdm.org.MdmOrgApi;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.uc.UcResultCode;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.account.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 加载数据权限：
 * 汇总账户全部已启用角色的 dataScope，得到主数据范围与可访问的部门集合（allowOrgIds），
 * 放入 LoginContext，由 BuildJwtTokenPipeline 签发进令牌，
 * 请求期再经 DataIsolationContextInterceptor 注入数据隔离上下文。
 *
 * <p>组织统一由主数据维护：orgId / allowOrgIds 都是 md_org.id。
 */
@Component
@RequiredArgsConstructor
public class LoadDataScopePipeline implements LoginPipeline {

    private final AccountService accountService;
    private final MdmOrgApi mdmOrgApi;

    private final Map<DataScopeEnum, Function<AccountService.AccountDTO, Set<Long>>> ALLOW_ORG_SUPPLIER = Map.of(
            DataScopeEnum.ALL, new Function<>() {
                @Override
                public Set<Long> apply(AccountService.AccountDTO accountDTO) {
                    return mdmOrgApi.list(MdmOrgApi.ListReq.builder()
                                    .status(EnableEnum.ENABLE)
                                    .limitSize(10000)
                                    .build()).stream()
                            .map(MdmOrgApi.OrgVO::getId)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toSet());
                }
            },
            DataScopeEnum.ORG, accountDTO -> accountDTO.getOrgId() == null
                    ? Set.of() : Set.of(accountDTO.getOrgId()),
            DataScopeEnum.ORG_AND_CHILD, new Function<>() {
                @Override
                public Set<Long> apply(AccountService.AccountDTO accountDTO) {
                    if (accountDTO.getOrgId() == null) {
                        return Set.of();
                    }
                    List<MdmOrgApi.OrgVO> tree = mdmOrgApi.tree(MdmOrgApi.TreeReq.builder()
                            .rootId(accountDTO.getOrgId())
                            .status(EnableEnum.ENABLE)
                            .build());
                    return TreeUtils.flatTree(tree).stream()
                            .map(MdmOrgApi.OrgVO::getId)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toSet());
                }
            },

            DataScopeEnum.CUSTOM, accountDTO -> accountDTO.getRoles().stream()
                    .filter(p -> p.getDataScope() == DataScopeEnum.CUSTOM)
                    .flatMap(p -> Optional.ofNullable(p.getDataScopeOrgIds()).orElse(List.of()).stream())
                    .collect(Collectors.toSet()),
            DataScopeEnum.SELF, accountDTO -> Set.of()

    );

    @Override
    public void login(LoginContext context) {
        // 只补查角色；orgId / org 已由领域 loader 装配到 context.account，数据范围基于该账号计算
        AccountService.AccountDTO withRoles = accountService.list(AccountService.ListReq.builder()
                        .id(context.getAccount().getId())
                        .needRoles(true)
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.ACCOUNT_NOT_FOUND::toException);
        AccountService.AccountDTO account = context.getAccount();
        account.setRoles(withRoles.getRoles());

        if (Objects.isNull(account.getRoles()) || account.getRoles().isEmpty()) {
            throw UcResultCode.ACCOUNT_NO_ROLE.toException();
        }

        // 主数据范围：取所有角色中权限最宽（priority 最小）者
        DataScopeEnum dataScope = account.getRoles().stream()
                .map(Role::getDataScope)
                .filter(Objects::nonNull)
                .min(Comparator.comparing(DataScopeEnum::getPriority))
                .orElse(DataScopeEnum.SELF);

        context.setDataScope(dataScope);
        context.setAllowOrgIds(ALLOW_ORG_SUPPLIER.get(dataScope).apply(account));
    }
}
