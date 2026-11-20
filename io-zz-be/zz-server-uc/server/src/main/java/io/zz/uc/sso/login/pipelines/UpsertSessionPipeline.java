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
    private final AccountSessionService accountSessionService;

    @Override
    public void login(LoginContext context) {
        AccountSession.AccountSessionBuilder<?, ?> builder = AccountSession.builder();
        AccountSession existsSession = context.getAccountSession();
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
            builder.accountId(context.getAccount().getId())
                    .appId(context.getApp().getId())
                    .appName(context.getApp().getName())
                    .accountName(context.getAccount().getAccountName())
                    .loginType(param.getLoginType())
                    .loginIp(param.getIp())
                    .loginOs(Optional.ofNullable(param.getOs()).map(Enum::name).orElse(null))
                    .loginVersion(param.getVersion())
                    .loginFingerprint(param.getFingerprint())
                    .loginTime(LocalDateTime.now());
        }

        AccountSessionService.UpsertDTO upsert = accountSessionService.upsert(AccountSessionService.UpsertReq.builder()
                .accountSession(builder.build())
                .operator(WebOperator.builder()
                        .operatorId(context.getAccount().getId())
                        .operatorName(context.getAccount().getAccountName())
                        .operatorOrgId(context.getAccount().getOrg().getId())
                        .operatorOrgName(context.getAccount().getOrg().getName())
                        .build())
                .build());
        context.setAccountSession(upsert.getSession());
    }
}
