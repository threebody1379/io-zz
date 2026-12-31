package io.zz.iam.sso.login;

import io.zz.support.common.enums.OsEnum;
import io.zz.support.common.web.context.ZzClient;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public abstract class LoginParam {
    @NotBlank(message = "客户端编码不能为空")
    String appCode;
    String version;
    String fingerprint;

    String ip;
    OsEnum os;

    public void setClient(ZzClient client) {
        this.ip = client.getIp();
        this.os = client.getOs();
    }

    public abstract LoginType getLoginType();

    public abstract void ensureLoginParam();
}
