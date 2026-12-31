package io.zz.iam.sso.login.pipelines.verify;

import io.zz.iam.sso.login.VerifyProvider;
import io.zz.iam.sso.login.params.UsernamePasswordParam;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.utils.PasswordUtils;
import org.springframework.stereotype.Component;

@Component
public class PasswordVerify implements VerifyProvider<UsernamePasswordParam> {

    @Override
    public void verify(UsernamePasswordParam param, Account account) {
        PasswordUtils.ensureMatch(param.getPassword(), account.getPassword());
    }
}
