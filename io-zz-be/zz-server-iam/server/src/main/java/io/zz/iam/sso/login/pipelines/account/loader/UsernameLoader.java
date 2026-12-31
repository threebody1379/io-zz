package io.zz.iam.sso.login.pipelines.account.loader;

import io.zz.iam.sso.login.LoadAccountProvider;
import io.zz.iam.sso.login.LoginPipeline;
import io.zz.iam.sso.login.params.UsernamePasswordParam;
import io.zz.iam.account.service.AccountService;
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
                        .build())
                .stream().findFirst().orElse(null);
    }
}
