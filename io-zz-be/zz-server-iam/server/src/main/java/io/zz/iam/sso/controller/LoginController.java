package io.zz.iam.sso.controller;

import io.zz.infra.captcha.api.CaptchaApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.context.ZzClient;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.log.ApiOplog;
import io.zz.support.web.log.IgnoreType;
import io.zz.iam.app.service.AppService;
import io.zz.iam.sso.login.LoginParam;
import io.zz.iam.sso.login.params.EmailParam;
import io.zz.iam.sso.login.params.PhoneParam;
import io.zz.iam.sso.login.params.RefreshTokenParam;
import io.zz.iam.sso.login.params.UsernamePasswordParam;
import io.zz.iam.sso.service.LoginService;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class LoginController {

    private final LoginService loginService;
    private final CaptchaApi captchaApi;
    private final ConfigClient configClient;
    private final AppService appService;

    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    @IgnoreAuth
    @PostMapping("/username/login")
    public LoginService.LoginResult usernameLogin(@RequestBody @Validated UsernamePasswordParam req,
                                                  @NotNull ZzClient client) {
        fillReq(req, client);
        return loginService.login(req);
    }

    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    @IgnoreAuth
    @PostMapping("/email/captcha/send")
    public void sendEmailCaptcha(@RequestBody @Validated EmailParam req,
                                 @NotNull ZzClient client) {
        fillReq(req, client);
        String ruleCode = configClient.getConfig(EmailParam.CONFIG_RULE_CODE, String.class);
        Zssert.checkStringNotEmpty(ruleCode, "当前应用没有配置验证码, 请联系管理员");
        captchaApi.send(CaptchaApi.SendReq.builder()
                .ruleCode(ruleCode)
                .recipient(req.getEmail())
                .bizType("LOGIN_CAPTCHA")
                .bizNo(req.getEmail())
                .build());
    }

    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    @IgnoreAuth
    @PostMapping("/email/login")
    public LoginService.LoginResult emailLogin(@RequestBody @Validated EmailParam req,
                                               @NotNull ZzClient client) {
        fillReq(req, client);
        return loginService.login(req);
    }

    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    @IgnoreAuth
    @PostMapping("/phone/captcha/send")
    public void sendPhoneCaptcha(@RequestBody @Validated PhoneParam req,
                                 @NotNull ZzClient client) {
        fillReq(req, client);
        String ruleCode = configClient.getConfig(PhoneParam.CONFIG_RULE_CODE, String.class);
        Zssert.checkStringNotEmpty(ruleCode, "当前应用没有配置验证码, 请联系管理员");
        captchaApi.send(CaptchaApi.SendReq.builder()
                .ruleCode(ruleCode)
                .recipient(req.getPhone())
                .bizType("LOGIN_CAPTCHA")
                .bizNo(req.getPhone())
                .build());
    }

    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    @IgnoreAuth
    @PostMapping("/phone/login")
    public LoginService.LoginResult phoneLogin(@RequestBody @Validated PhoneParam req,
                                               @NotNull ZzClient client) {
        fillReq(req, client);
        return loginService.login(req);
    }

    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    @IgnoreAuth
    @PostMapping("/refresh")
    public LoginService.LoginResult refresh(@RequestBody @Validated RefreshTokenParam req,
                                            @NotNull ZzClient client) {
        fillReq(req, client);
        return loginService.refresh(req);
    }

    private void fillReq(LoginParam req, ZzClient zzClient) {
        req.setClient(zzClient);
        AppService.AppDTO app = appService.getByCode(req.getAppCode());
        Zssert.checkNonNull(app, "应用不存在");
        DataIsolationContext.init(app.getTenantId());
    }
}
