package io.zz.uc.sso.login.pipelines.account.loader;

import io.zz.uc.sso.login.LoadAccountProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.EmailParam;
import io.zz.uc.account.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EmailLoader implements LoadAccountProvider<EmailParam> {

    private final AccountService accountService;

    @Override
    public AccountService.AccountDTO load(LoginPipeline.LoginContext<EmailParam> context) {
        return accountService.list(AccountService.ListReq.builder()
                        .appId(context.getApp().getId())
                        .email(context.getParam().getEmail())
                        .needOrg(true)
                        .build())
                .stream().findFirst().orElse(null);
    }
}
