package io.zz.iam.sso.login.pipelines;

import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.iam.IamResultCode;
import io.zz.iam.sso.login.LoginPipeline;
import io.zz.iam.sso.login.LoginType;
import io.zz.iam.sso.login.VerifyProvider;
import io.zz.iam.account.entity.Account;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 登录校验：应用允许的登录方式、账户状态（通用校验） + 按登录方式路由到 VerifyProvider 校验凭证
 */
@Component
@RequiredArgsConstructor
public class VerifyPipeline implements LoginPipeline {

    private final ApplicationContext applicationContext;

    private Map<LoginType, VerifyProvider> providers;

    /**
     * 遍历 LoginType 枚举注册全部校验器（含 ID -> EmptyVerify，供 refresh 场景做通用状态校验）
     */
    @PostConstruct
    public void init() {
        providers = Arrays.stream(LoginType.values())
                .collect(Collectors.toMap(Function.identity(),
                        type -> applicationContext.getBean(type.getVerifyBean())));
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void login(LoginContext context) {
        Account account = context.getAccount();

        // 应用允许的登录方式：allowLoginTypes 为空表示不限制
        Set<LoginType> allowLoginTypes = context.getApp().getAllowLoginTypes();
        if (!CollectionUtils.isEmpty(allowLoginTypes)) {
            Zssert.check(allowLoginTypes.contains(context.getParam().getLoginType()),
                    IamResultCode.LOGIN_TYPE_FORBIDDEN);
        }

        // 账户状态
        Zssert.check(EnableEnum.ENABLE.equals(account.getStatus()), IamResultCode.ACCOUNT_DISABLED);

        VerifyProvider provider = providers.get(context.getParam().getLoginType());
        Zssert.checkNonNull(provider, IamResultCode.UNSUPPORTED_LOGIN_TYPE);
        provider.verify(context.getParam(), account);
    }
}
