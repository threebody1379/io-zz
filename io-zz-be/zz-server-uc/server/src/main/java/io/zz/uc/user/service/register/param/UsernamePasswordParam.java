package io.zz.uc.user.service.register.param;

import io.zz.uc.user.service.register.RegisterParam;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class UsernamePasswordParam extends RegisterParam {

    public static final String INVITATION_CAPTCHA_RULE_CODE = "uc.user.register.invitation.captcha.rule";

    @NotBlank(message = "用户名不能为空")
    String username;
    @NotBlank(message = "密码不能为空")
    String password;
    @NotBlank(message = "邀请码不能为空")
    String invitationCode;
}