package io.zz.iam.sso.login.params;

import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.LoginType;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class RefreshTokenParam extends LoginParam {
    @NotEmpty(message = "refreshToken不能为空")
    String refreshToken;

    @Override
    public LoginType getLoginType() {
        return LoginType.REFRESH_TOKEN;
    }

    @Override
    public void ensureLoginParam() {

    }
}