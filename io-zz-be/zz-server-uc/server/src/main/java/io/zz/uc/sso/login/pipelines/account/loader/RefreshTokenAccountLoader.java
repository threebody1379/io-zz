package io.zz.uc.sso.login.pipelines.account.loader;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.web.config.WebProperties;
import io.zz.support.common.utils.TokenUtils;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.uc.sso.login.LoadAccountProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.RefreshTokenParam;
import io.zz.uc.account.entity.AccountSession;
import io.zz.uc.account.service.AccountService;
import io.zz.uc.account.service.AccountSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RefreshTokenAccountLoader implements LoadAccountProvider<RefreshTokenParam> {

    private final AccountService accountService;
    private final WebProperties webProperties;
    private final AccountSessionService accountSessionService;

    @Override
    public AccountService.AccountDTO load(LoginPipeline.LoginContext<RefreshTokenParam> context) {
        ZzAccount zzAccount = TokenUtils.decode(context.getParam().getRefreshToken(), webProperties.getContext().getSecretKey());

        //刷新token时 原session必须有效
        AccountSessionService.AccountSessionDTO session = accountSessionService.list(AccountSessionService.ListReq.builder()
                .id(zzAccount.getSessionId())
                .build()).stream().findFirst().orElseThrow(ResultCode.TOKEN_INVALID::toException);
        Zssert.check(session.getStatus() == AccountSession.Status.LOGGED_IN, ResultCode.TOKEN_INVALID);
        context.setAccountSession(session);

        // 校验Session是否退出
        return accountService.list(AccountService.ListReq.builder()
                .id(zzAccount.getAccountId())
                .needOrg(true)
                .build()).stream().findFirst().orElse(null);
    }
}
