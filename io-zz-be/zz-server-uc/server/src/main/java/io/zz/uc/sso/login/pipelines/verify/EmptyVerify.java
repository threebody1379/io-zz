package io.zz.uc.sso.login.pipelines.verify;

import io.zz.uc.sso.login.LoginParam;
import io.zz.uc.sso.login.VerifyProvider;
import io.zz.uc.user.entity.User;
import org.springframework.stereotype.Component;

@Component
public class EmptyVerify implements VerifyProvider<LoginParam> {

    @Override
    public void verify(LoginParam param, User user) {

    }
}
