package io.zz.iam.sso.login.params;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.RegexUtils;
import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.LoginType;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class PhoneParam extends LoginParam {
    public static final String CONFIG_RULE_CODE = "iam.sso.login.phone.captcha.rule";

    @NotNull(message = "手机号不能为空")
    String phone;
    String code;


    @Override
    public LoginType getLoginType() {
        return LoginType.PHONE_SMS;
    }

    @Override
    public void ensureLoginParam() {
        Zssert.checkStringNotEmpty(phone, "手机不能为空");
        Zssert.isTrue(RegexUtils.MOBILE_PATTERN.matcher(phone).matches(), "手机格式不正确");
        Zssert.checkStringNotEmpty(code, "验证码不能为空");
    }

}