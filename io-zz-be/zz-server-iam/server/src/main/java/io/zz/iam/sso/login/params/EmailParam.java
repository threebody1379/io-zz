package io.zz.iam.sso.login.params;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.RegexUtils;
import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.LoginType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class EmailParam extends LoginParam {
    public static final String CONFIG_RULE_CODE = "iam.sso.login.email.captcha.rule";

    @NotBlank(message = "邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    String email;
    String code;

    @Override
    public LoginType getLoginType() {
        return LoginType.EMAIL;
    }

    @Override
    public void ensureLoginParam() {
        Zssert.checkStringNotEmpty(email, "邮箱不能为空");
        Zssert.isTrue(RegexUtils.EMAIL_PATTERN.matcher(email).matches(), "邮箱格式不正确");
        Zssert.checkStringNotEmpty(code, "验证码不能为空");
    }

}