package io.zz.iam.sso.login.pipelines.verify;

import io.zz.infra.captcha.api.CaptchaApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.exception.Zssert;
import io.zz.iam.sso.login.VerifyProvider;
import io.zz.iam.sso.login.params.EmailParam;
import io.zz.iam.account.entity.Account;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EmailVerify implements VerifyProvider<EmailParam> {
    private final CaptchaApi captchaApi;
    private final ConfigClient configClient;

    @Override
    public void verify(EmailParam param, Account account) {
        String ruleCode = configClient.getConfig(EmailParam.CONFIG_RULE_CODE, String.class);
        Zssert.checkStringNotEmpty(ruleCode, "验证码规则不能为空");
        captchaApi.verify(CaptchaApi.VerifyReq.builder()
                .ruleCode(ruleCode)
                .recipient(param.getEmail())
                .code(param.getCode())
                .build());
        return;
    }
}
