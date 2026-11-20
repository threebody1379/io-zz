package io.zz.uc.sso.login.pipelines.verify;

import io.zz.uc.sso.login.VerifyProvider;
import io.zz.uc.sso.login.params.UsernamePasswordParam;
import io.zz.uc.account.entity.Account;
import io.zz.uc.account.utils.PasswordUtils;
import org.springframework.stereotype.Component;

@Component
public class PasswordVerify implements VerifyProvider<UsernamePasswordParam> {

    @Override
    public void verify(UsernamePasswordParam param, Account account) {
        PasswordUtils.ensureMatch(param.getPassword(), account.getPassword());
    }
}
