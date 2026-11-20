package io.zz.iam.sso.login.pipelines;

import io.zz.support.common.exception.Zssert;
import io.zz.iam.IamResultCode;
import io.zz.iam.sso.login.LoadAccountProvider;
import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.LoginPipeline;
import io.zz.iam.sso.login.LoginType;
import io.zz.iam.account.service.AccountService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 根据登录参数类型路由到对应的 LoadAccountProvider 加载账户
 */
@Component
@RequiredArgsConstructor
public class LoadAccountPipeline implements LoginPipeline {
    private final ApplicationContext applicationContext;

    private Map<LoginType, LoadAccountProvider> providers;

    /**
     * 遍历 LoginType 枚举注册全部 loader（含 ID，供 refresh 使用），新增登录方式只需扩展枚举
     */
    @PostConstruct
    public void init() {
        providers = Arrays.stream(LoginType.values())
                .collect(Collectors.toMap(Function.identity(),
                        type -> applicationContext.getBean(type.getAccountLoaderBean())));
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void login(LoginContext context) {
        LoginParam param = context.getParam();
        LoadAccountProvider<LoginParam> provider = providers.get(param.getLoginType());

        Zssert.checkNonNull(provider, IamResultCode.UNSUPPORTED_LOGIN_TYPE);

        // loader 只加载账号本体；后续 LoadRefDomainPipeline 按 domainType 路由到领域 loader，
        // 直接查询主数据补齐人员 / 组织 / 岗位并放入 LoginContext。
        AccountService.AccountDTO account = provider.load(context);
        Zssert.checkNonNull(account, IamResultCode.ACCOUNT_NOT_FOUND);
        context.setAccount(account);
    }
}
