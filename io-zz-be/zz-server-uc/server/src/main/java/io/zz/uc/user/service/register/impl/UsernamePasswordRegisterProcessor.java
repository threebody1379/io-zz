package io.zz.uc.user.service.register.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.infra.captcha.api.CaptchaApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.uc.user.dao.UserMapper;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.register.UserRegisterProcessor;
import io.zz.uc.user.service.register.param.UsernamePasswordParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 用户名 + 密码 注册
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UsernamePasswordRegisterProcessor implements UserRegisterProcessor<UsernamePasswordParam> {

    private final UserService userService;
    private final UserMapper userMapper;
    private final CaptchaApi captchaApi;
    private final ConfigClient configClient;

    @Override
    public ProcessResult process(RegisterContext<UsernamePasswordParam> context) {
        UsernamePasswordParam param = context.getParams();

        String captchaRuleCode = configClient.getConfig(UsernamePasswordParam.INVITATION_CAPTCHA_RULE_CODE, String.class);
        Zssert.checkStringNotEmpty(captchaRuleCode, "邀请验证码规则不能为空");
        captchaApi.verify(CaptchaApi.VerifyReq.builder()
                .ruleCode(captchaRuleCode)
                .recipient(param.getInvitationCode())
                .code(param.getInvitationCode())
                .operator(WebOperator.SYS)
                .build());

        Long appId = context.getApp().getId();
        String username = param.getUsername().trim();

        // 同应用下用户名唯一性校验，命中时返回友好的失败结果而非抛异常
        long exist = userMapper.selectCount(Wrappers.<User>lambdaQuery()
                .eq(User::getAppId, appId)
                .eq(User::getUsername, username));
        if (exist > 0) {
            return ProcessResult.fail("该用户名已注册");
        }

        UserService.UpsertDTO upserted = userService.upsert(UserService.UpsertReq.builder()
                .user(User.builder()
                        .username(username)
                        .password(param.getPassword())
                        .nickName(username)
                        .appId(appId)
                        .status(EnableEnum.ENABLE)
                        .build())
                .scene(context.getScene())
                // 注册为匿名/系统发起，无登录上下文，落库操作人记系统
                .operator(WebOperator.SYS)
                .build());

        return ProcessResult.success(Map.of("userId", upserted.getUser().getId()));
    }
}
