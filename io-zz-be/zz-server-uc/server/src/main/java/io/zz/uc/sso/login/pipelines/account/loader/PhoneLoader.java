package io.zz.uc.sso.login.pipelines.account.loader;

import io.zz.uc.sso.login.LoadAccountProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.PhoneParam;
import io.zz.uc.account.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PhoneLoader implements LoadAccountProvider<PhoneParam> {

    private final AccountService accountService;

    @Override
    public AccountService.AccountDTO load(LoginPipeline.LoginContext<PhoneParam> context) {

        return accountService.list(AccountService.ListReq.builder()
                .appId(context.getApp().getId())
                .phone(context.getParam().getPhone())
                .needOrg(true)
                .build()).stream().findFirst().orElse(null);
    }
}
