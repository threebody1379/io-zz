package io.zz.iam.sso.login.pipelines.verify;

import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.VerifyProvider;
import io.zz.iam.account.entity.Account;
import org.springframework.stereotype.Component;

@Component
public class EmptyVerify implements VerifyProvider<LoginParam> {

    @Override
    public void verify(LoginParam param, Account account) {

    }
}
