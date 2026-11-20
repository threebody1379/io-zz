package io.zz.uc.sso.login.pipelines.user.loader;

import io.zz.uc.sso.login.LoadUserProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.UsernamePasswordParam;
import io.zz.uc.account.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UsernameLoader implements LoadUserProvider<UsernamePasswordParam> {

    private final AccountService userService;

    @Override
    public AccountService.AccountDTO load(LoginPipeline.LoginContext<UsernamePasswordParam> context) {
        return userService.list(AccountService.ListReq.builder()
                        .appId(context.getApp().getId())
                        .username(context.getParam().getUsername())
                        .needOrg(true)
                        .build())
                .stream().findFirst().orElse(null);
    }
}
