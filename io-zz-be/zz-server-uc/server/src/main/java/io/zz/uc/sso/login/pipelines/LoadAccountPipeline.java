package io.zz.uc.sso.login.pipelines;

import io.zz.support.common.exception.Zssert;
import io.zz.uc.UcResultCode;
import io.zz.uc.sso.login.LoadAccountProvider;
import io.zz.uc.sso.login.LoginParam;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.LoginType;
import io.zz.uc.account.service.AccountService;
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

        Zssert.checkNonNull(provider, UcResultCode.UNSUPPORTED_LOGIN_TYPE);

        // loader 内部走 AccountService.list()：账号按 ref_type + ref_id 关联业务主体，
        // 由 AccountServiceImpl.assemble() 调用主数据 PersonApi 取回人员、组织与岗位，
        // 供后续 LoginResult / JWT / 数据范围使用。
        AccountService.AccountDTO account = provider.load(context);
        Zssert.checkNonNull(account, UcResultCode.ACCOUNT_NOT_FOUND);
        context.setAccount(account);
    }
}
