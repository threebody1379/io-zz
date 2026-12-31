package io.zz.iam.account.service.profile.impl;

import io.zz.infra.captcha.api.CaptchaApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.RegexUtils;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.service.AccountService;
import io.zz.iam.account.service.profile.AccountProfileProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UpdatePhoneProcessor implements AccountProfileProcessor {
    private static final String RULE_CODE = "iam.account.profile.phone.change.captcha.rule";
    private final AccountService accountService;
    private final ConfigClient configClient;
    private final CaptchaApi captchaApi;

    @Override
    public ProcessResult ensure(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        param.check();
        String ruleCode = configClient.getConfig(RULE_CODE, String.class);
        Zssert.checkStringNotEmpty(ruleCode, "更换手机的验证码规则不存在");
        captchaApi.send(CaptchaApi.SendReq.builder()
                .ruleCode(ruleCode)
                .recipient(param.getPhone())
                .bizType("ACCOUNT_PROFILE")
                .bizNo(context.getAccount().getId() + "")
                .build());

        return AccountProfileProcessor.super.ensure(context);
    }

    @Override
    public ProcessResult process(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        param.check();

        String ruleCode = configClient.getConfig(RULE_CODE, String.class);
        Zssert.checkStringNotEmpty(ruleCode, "更换手机的验证码规则不存在");
        captchaApi.verify(CaptchaApi.VerifyReq.builder()
                .ruleCode(ruleCode)
                .recipient(param.getPhone())
                .code(param.getCode())
                .build());

        accountService.upsert(AccountService.UpsertReq.builder()
                .account(Account.builder()
                        .id(context.getAccount().getId())
                        .phone(param.getPhone())
                        .build())
                .scene(context.getScene())
                .operator(context.getOperator())
                .build());

        return null;
    }

    @Data
    private static class Param {
        private String phone;
        private String code;

        void check() {
            Zssert.checkStringNotEmpty(getPhone(), "邮箱不存在");
            Zssert.checkStringMatch(getPhone(), RegexUtils.MOBILE_PATTERN, "邮箱格式错误");
        }
    }
}
