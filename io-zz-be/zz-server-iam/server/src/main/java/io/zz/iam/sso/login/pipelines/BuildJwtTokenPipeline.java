package io.zz.iam.sso.login.pipelines;

import io.zz.support.web.config.WebProperties;
import io.zz.support.common.utils.TokenUtils;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.iam.app.service.AppService;
import io.zz.iam.sso.login.LoginPipeline;
import io.zz.iam.account.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 签发访问令牌与刷新令牌：有效期优先取应用配置，未配置用全局默认
 */
@Component
@RequiredArgsConstructor
public class BuildJwtTokenPipeline implements LoginPipeline {

    private final WebProperties webProperties;

    @Override
    public void login(LoginContext context) {
        AppService.AppDTO app = context.getApp();
        TokenUtils.TokenDTO accessToken = TokenUtils.encode(build(context, ZzAccount.TokenType.ACCESS),
                webProperties.getContext().getSecretKey(), app.getAccessTokenTtl());
        TokenUtils.TokenDTO refreshToken = TokenUtils.encode(build(context, ZzAccount.TokenType.REFRESH),
                webProperties.getContext().getSecretKey(), app.getRefreshTokenTtl());
        context.setToken(Token.builder()
                .accessToken(accessToken.getToken())
                .refreshToken(refreshToken.getToken())
                .expiresIn(accessToken.getExpireSecs())
                .build());
    }

    private static ZzAccount build(LoginContext context, ZzAccount.TokenType tokenType) {
        AccountService.AccountDTO account = context.getAccount();
        ZzAccount.ZzAccountBuilder<?, ?> builder = ZzAccount.builder()
                .sessionId(context.getAccountSession().getId())
                .tokenType(tokenType)
                .accountId(account.getId())
                .domainId(account.getDomainId());

        // refresh 只用于定位 session 与账号，刷新时会重新查库装配完整账户，无需重复携带领域数据
        if (tokenType == ZzAccount.TokenType.ACCESS) {
            AppService.AppDTO app = context.getApp();
            builder.accountName(account.getAccountName())
                    .domainType(account.getDomainType())
                    .nickName(context.getNickName())
                    .appCode(app.getCode())
                    .tenantId(account.getTenantId())
                    .domainData(context.getDomainData());
        }
        return builder.build();
    }

}
