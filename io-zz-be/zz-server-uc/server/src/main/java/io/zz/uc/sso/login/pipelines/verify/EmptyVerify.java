package io.zz.uc.sso.login.pipelines.verify;

import io.zz.uc.sso.login.LoginParam;
import io.zz.uc.sso.login.VerifyProvider;
import io.zz.uc.account.entity.Account;
import org.springframework.stereotype.Component;

@Component
public class EmptyVerify implements VerifyProvider<LoginParam> {

    @Override
    public void verify(LoginParam param, Account account) {

    }
}
