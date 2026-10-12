package io.zz.uc.user.service.profile.impl;

import io.zz.infra.captcha.api.CaptchaApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.RegexUtils;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.profile.UserProfileProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UpdatePhoneProcessor implements UserProfileProcessor {
    private static final String RULE_CODE = "uc.user.profile.phone.change.captcha.rule";
    private final UserService userService;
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
                .bizType("USER_PROFILE")
                .bizNo(context.getUser().getId() + "")
                .build());

        return UserProfileProcessor.super.ensure(context);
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

        userService.upsert(UserService.UpsertReq.builder()
                .user(User.builder()
                        .id(context.getUser().getId())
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
