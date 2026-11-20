package io.zz.iam.sso.login.pipelines;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.common.web.context.ZzContext;
import io.zz.iam.IamResultCode;
import io.zz.iam.account.service.AccountService;
import io.zz.iam.sso.login.LoadDomainProvider;
import io.zz.iam.sso.login.LoginPipeline;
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
    private final AppRuntime appRuntime;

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
        Zssert.checkNonNull(account, IamResultCode.ACCOUNT_NOT_FOUND);
        // 历史账号领域类型允许为空，按企业内部员工处理
        if (account.getDomainType() == null) {
            account.setDomainType(DomainType.EMPLOYEE);
        }
        LoadDomainProvider provider = providerMap.get(account.getDomainType());
        Zssert.checkNonNull(provider, IamResultCode.UNSUPPORTED_DOMAIN_TYPE);
        initTemporaryLoginContext(context, account);
        provider.load(context);
    }

    /**
     * 登录阶段尚未签发正式令牌，但账号与凭证已校验通过。
     * 临时设置当前账号上下文，使领域 loader 查询主数据时能通过 Zz-Account 透传已校验身份。
     */
    private void initTemporaryLoginContext(LoginContext context, AccountService.AccountDTO account) {
        if (ZzContext.getAccountOpt().isPresent()) {
            return;
        }
        ZzAccount temporaryAccount = ZzAccount.builder()
                .tokenType(ZzAccount.TokenType.ACCESS)
                .accountId(account.getId())
                .accountName(account.getAccountName())
                .domainType(account.getDomainType())
                .tenantId(account.getTenantId())
                .appCode(context.getApp().getCode())
                .build();
        ZzContext.init(appRuntime.getServername(), temporaryAccount);
    }
}
