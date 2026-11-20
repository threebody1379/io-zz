package io.zz.uc.sso.login.pipelines;

import io.zz.support.common.web.WebOperator;
import io.zz.uc.sso.login.LoginParam;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.account.entity.AccountSession;
import io.zz.uc.account.service.AccountSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 保存AccountSession
 */
@Component
@RequiredArgsConstructor
public class UpsertSessionPipeline implements LoginPipeline {
    private final AccountSessionService userSessionService;

    @Override
    public void login(LoginContext context) {
        AccountSession.AccountSessionBuilder<?, ?> builder = AccountSession.builder();
        AccountSession existsSession = context.getUserSession();
        LoginParam param = context.getParam();
        if (existsSession != null) {
            builder.id(existsSession.getId())
                    .refreshIp(param.getIp())
                    .refreshOs(Optional.ofNullable(param.getOs()).map(Enum::name).orElse(null))
                    .refreshVersion(param.getVersion())
                    .refreshFingerprint(param.getFingerprint())
                    .refreshTime(LocalDateTime.now())
                    .refreshTimes(existsSession.getRefreshTimes() + 1);
        } else {
            builder.accountId(context.getUser().getId())
                    .appId(context.getApp().getId())
                    .appName(context.getApp().getName())
                    .username(context.getUser().getUsername())
                    .loginType(param.getLoginType())
                    .loginIp(param.getIp())
                    .loginOs(Optional.ofNullable(param.getOs()).map(Enum::name).orElse(null))
                    .loginVersion(param.getVersion())
                    .loginFingerprint(param.getFingerprint())
                    .loginTime(LocalDateTime.now());
        }

        AccountSessionService.UpsertDTO upsert = userSessionService.upsert(AccountSessionService.UpsertReq.builder()
                .userSession(builder.build())
                .operator(WebOperator.builder()
                        .operatorId(context.getUser().getId())
                        .operatorName(context.getUser().getUsername())
                        .operatorOrgId(context.getUser().getOrg().getId())
                        .operatorOrgName(context.getUser().getOrg().getName())
                        .build())
                .build());
        context.setUserSession(upsert.getSession());
    }
}
