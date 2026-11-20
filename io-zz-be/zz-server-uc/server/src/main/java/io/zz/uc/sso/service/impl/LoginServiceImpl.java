package io.zz.uc.sso.service.impl;

import io.zz.uc.sso.login.pipelines.*;
import io.zz.uc.sso.service.LoginService;
import io.zz.uc.sso.login.LoginParam;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.LoginPipeline.LoginContext;
import io.zz.uc.sso.login.LoginPipeline.Token;
import io.zz.uc.sso.login.params.RefreshTokenParam;
import io.zz.uc.account.service.AccountService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LoginServiceImpl implements LoginService {
    private final ApplicationContext applicationContext;
    private List<LoginPipeline> pipelines;


    /**
     * 显示定义 pipeline
     */
    @PostConstruct
    public void init() {
        pipelines = List.of(
                applicationContext.getBean(LoadAppPipeline.class),
                applicationContext.getBean(LoadAccountPipeline.class),
                applicationContext.getBean(VerifyPipeline.class),
                applicationContext.getBean(LoadRefDomainPipeline.class),
                applicationContext.getBean(UpsertSessionPipeline.class),
                applicationContext.getBean(LoadDataScopePipeline.class),
                applicationContext.getBean(BuildJwtTokenPipeline.class)
        );
    }

    @Override
    @Transactional
    public LoginResult login(LoginParam param) {
        param.ensureLoginParam();
        LoginContext<LoginParam> context = LoginContext.<LoginParam>builder().param(param).build();
        for (LoginPipeline pipeline : pipelines) {
            pipeline.login(context);
        }
        AccountService.AccountDTO account = context.getAccount();
        Token token = context.getToken();
        return buildLoginResult(account, param.getAppCode(),
                token.getAccessToken(), token.getRefreshToken(), token.getExpiresIn());
    }

    @Override
    @Transactional
    public LoginResult refresh(RefreshTokenParam req) {

        LoginContext<RefreshTokenParam> context = LoginContext.<RefreshTokenParam>builder()
                .param(req)
                .build();
        for (LoginPipeline pipeline : pipelines) {
            pipeline.login(context);
        }
        AccountService.AccountDTO account = context.getAccount();
        Token token = context.getToken();
        return buildLoginResult(account, req.getAppCode(),
                token.getAccessToken(), token.getRefreshToken(), token.getExpiresIn());
    }

    private LoginResult buildLoginResult(AccountService.AccountDTO account, String appCode,
                                         String accessToken, String refreshToken, Integer expiresIn) {
        return LoginResult.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(expiresIn)
                .accountId(account.getId())
                .accountName(account.getAccountName())
                .refType(account.getRefType())
                .refId(account.getRefId())
                .nickName(account.getNickName())
                .avatar(account.getAvatar())
                .appCode(appCode)
                .orgId(account.getOrgId())
                .build();
    }
}
