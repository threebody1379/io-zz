package io.zz.iam.sso.login;

import io.zz.iam.sso.login.pipelines.account.loader.EmailLoader;
import io.zz.iam.sso.login.pipelines.account.loader.PhoneLoader;
import io.zz.iam.sso.login.pipelines.account.loader.RefreshTokenAccountLoader;
import io.zz.iam.sso.login.pipelines.account.loader.UsernameLoader;
import io.zz.iam.sso.login.pipelines.verify.EmailVerify;
import io.zz.iam.sso.login.pipelines.verify.EmptyVerify;
import io.zz.iam.sso.login.pipelines.verify.PasswordVerify;
import io.zz.iam.sso.login.pipelines.verify.SmsVerify;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 登录方式：扩展登录方式只需新增枚举项并实现对应 LoadAccountProvider / VerifyProvider
 */
@Getter
@AllArgsConstructor
public enum LoginType {
    USERNAME_PASSWORD("用户名+密码", UsernameLoader.class, PasswordVerify.class),
    PHONE_SMS("手机+短信短信", PhoneLoader.class, SmsVerify.class),
    EMAIL("邮箱+验证码", EmailLoader.class, EmailVerify.class),
    REFRESH_TOKEN("RefreshToken场景", RefreshTokenAccountLoader.class, EmptyVerify.class);
    private final String desc;
    private final Class<? extends LoadAccountProvider> accountLoaderBean;
    private final Class<? extends VerifyProvider> verifyBean;
}
