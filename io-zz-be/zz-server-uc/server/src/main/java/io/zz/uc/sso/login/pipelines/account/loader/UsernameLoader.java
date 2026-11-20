package io.zz.uc.sso.login.pipelines.account.loader;

import io.zz.uc.sso.login.LoadAccountProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.UsernamePasswordParam;
import io.zz.uc.account.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UsernameLoader implements LoadAccountProvider<UsernamePasswordParam> {

    private final AccountService accountService;

    @Override
    public AccountService.AccountDTO load(LoginPipeline.LoginContext<UsernamePasswordParam> context) {
        return accountService.list(AccountService.ListReq.builder()
                        .appId(context.getApp().getId())
                        .accountName(context.getParam().getUsername())
                        .needOrg(true)
                        .build())
                .stream().findFirst().orElse(null);
    }
}
