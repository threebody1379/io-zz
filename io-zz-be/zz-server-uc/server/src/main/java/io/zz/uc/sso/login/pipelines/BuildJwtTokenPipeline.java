package io.zz.uc.sso.login.pipelines;

import io.zz.support.web.config.WebProperties;
import io.zz.support.common.utils.TokenUtils;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.uc.app.service.AppService;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.account.service.AccountService;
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
        AccountService.AccountDTO user = context.getUser();
        AppService.AppDTO app = context.getApp();

        return ZzAccount.builder()
                .sessionId(context.getUserSession().getId())
                .tokenType(tokenType)
                .accountId(user.getId())
                .accountName(user.getUsername())
                .nickName(user.getNickName())
                .appCode(app.getCode())
                .dataScope(context.getDataScope())
                .tenantId(user.getTenantId())
                .orgId(user.getOrg() == null ? null : user.getOrg().getId())
                .orgName(user.getOrg() == null ? null : user.getOrg().getName())
                .allowOrgIds(context.getAllowOrgIds())
                .build();
    }

}
