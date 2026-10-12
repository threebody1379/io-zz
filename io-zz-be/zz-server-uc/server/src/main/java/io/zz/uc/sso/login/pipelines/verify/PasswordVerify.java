package io.zz.uc.sso.login.pipelines.verify;

import io.zz.uc.sso.login.VerifyProvider;
import io.zz.uc.sso.login.params.UsernamePasswordParam;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.utils.PasswordUtils;
import org.springframework.stereotype.Component;

@Component
public class PasswordVerify implements VerifyProvider<UsernamePasswordParam> {

    @Override
    public void verify(UsernamePasswordParam param, User user) {
        PasswordUtils.ensureMatch(param.getPassword(), user.getPassword());
    }
}
