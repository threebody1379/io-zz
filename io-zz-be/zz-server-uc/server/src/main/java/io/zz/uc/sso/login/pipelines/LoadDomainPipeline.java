package io.zz.uc.sso.login.pipelines;

import io.zz.support.common.enums.DomainType;
import io.zz.support.common.exception.Zssert;
import io.zz.uc.UcResultCode;
import io.zz.uc.account.service.AccountService;
import io.zz.uc.sso.login.LoadDomainProvider;
import io.zz.uc.sso.login.LoginPipeline;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 按账号领域类型（{@link DomainType}）路由到领域数据 loader，把人员 / 会员等主体信息装配到 LoginContext。
 * <p>新增领域只需新增 {@link LoadDomainProvider} 实现，无需改动本流水线。
 */
@Component
@RequiredArgsConstructor
public class LoadDomainPipeline implements LoginPipeline {

    private final List<LoadDomainProvider> providers;

    private Map<DomainType, LoadDomainProvider> providerMap;

    @PostConstruct
    public void init() {
        providerMap = providers.stream()
                .collect(Collectors.toMap(LoadDomainProvider::domainType, Function.identity(), (a, b) -> a));
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void login(LoginContext context) {
        AccountService.AccountDTO account = context.getAccount();
        Zssert.checkNonNull(account, UcResultCode.ACCOUNT_NOT_FOUND);
        // 历史账号领域类型允许为空，按企业内部员工处理
        if (account.getDomainType() == null) {
            account.setDomainType(DomainType.EMPLOYEE);
        }
        LoadDomainProvider provider = providerMap.get(account.getDomainType());
        Zssert.checkNonNull(provider, UcResultCode.UNSUPPORTED_DOMAIN_TYPE);
        provider.load(context);
    }
}
