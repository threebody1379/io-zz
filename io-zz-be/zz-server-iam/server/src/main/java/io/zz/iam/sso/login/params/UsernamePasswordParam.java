package io.zz.iam.sso.login.params;

import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.LoginType;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class UsernamePasswordParam extends LoginParam {
    @NotBlank(message = "用户名不能为空")
    String username;
    @NotBlank(message = "密码不能为空")
    String password;

    @Override
    public LoginType getLoginType() {
        return LoginType.USERNAME_PASSWORD;
    }

    @Override
    public void ensureLoginParam() {

    }
}