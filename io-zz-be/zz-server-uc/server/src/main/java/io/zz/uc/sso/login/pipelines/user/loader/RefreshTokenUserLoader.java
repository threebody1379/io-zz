package io.zz.uc.sso.login.pipelines.user.loader;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.web.config.WebProperties;
import io.zz.support.common.utils.TokenUtils;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.uc.sso.login.LoadUserProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.RefreshTokenParam;
import io.zz.uc.account.entity.AccountSession;
import io.zz.uc.account.service.AccountService;
import io.zz.uc.account.service.AccountSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RefreshTokenUserLoader implements LoadUserProvider<RefreshTokenParam> {

    private final AccountService userService;
    private final WebProperties webProperties;
    private final AccountSessionService userSessionService;

    @Override
    public AccountService.AccountDTO load(LoginPipeline.LoginContext<RefreshTokenParam> context) {
        ZzAccount zzUser = TokenUtils.decode(context.getParam().getRefreshToken(), webProperties.getContext().getSecretKey());

        //刷新token时 原session必须有效
        AccountSessionService.AccountSessionDTO session = userSessionService.list(AccountSessionService.ListReq.builder()
                .id(zzUser.getSessionId())
                .build()).stream().findFirst().orElseThrow(ResultCode.TOKEN_INVALID::toException);
        Zssert.check(session.getStatus() == AccountSession.Status.LOGGED_IN, ResultCode.TOKEN_INVALID);
        context.setUserSession(session);

        // 校验Session是否退出
        return userService.list(AccountService.ListReq.builder()
                .id(zzUser.getAccountId())
                .needOrg(true)
                .build()).stream().findFirst().orElse(null);
    }
}
