package io.zz.infra.captcha.controller;

import io.zz.infra.captcha.api.CaptchaApi;
import io.zz.infra.captcha.service.CaptchaCodeService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.web.context.IgnoreAuth;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * 验证码 发送/校验 对外接口（供其它服务/前端调用）。
 * 与管理端记录维护接口（/captcha/page 等）分开，遵循 sms/email 的能力接口模式。
 */
@RestController
@RequestMapping("/captcha")
@RequiredArgsConstructor
public class CaptchaCodeController implements CaptchaApi {

    private final CaptchaCodeService captchaCodeService;

    @IgnoreAuth
    @Override
    @PostMapping("/send")
    public SendResp send(@RequestBody @Validated SendReq req) {
        CaptchaCodeService.SendResp resp = captchaCodeService.send(CaptchaCodeService.SendReq.builder()
                .ruleCode(req.getRuleCode())
                .recipient(req.getRecipient())
                .params(req.getParams())
                .code(req.getCode())
                .bizType(req.getBizType())
                .bizNo(req.getBizNo())
                .operator(fillOperator(req.getOperator()))
                .build());
        return SendResp.builder()
                .id(resp.getId())
                .ruleCode(resp.getRuleCode())
                .recipient(resp.getRecipient())
                .expireTime(resp.getExpireTime())
                .expireSeconds(resp.getExpireSeconds())
                .code(resp.getCode())
                .build();
    }

    @IgnoreAuth
    @Override
    @PostMapping("/verify")
    public void verify(@RequestBody @Validated VerifyReq req) {
        captchaCodeService.verify(CaptchaCodeService.VerifyReq.builder()
                .ruleCode(req.getRuleCode())
                .recipient(req.getRecipient())
                .code(req.getCode())
                .operator(fillOperator(req.getOperator()))
                .build());
    }

    /**
     * 未登录（网关/服务间调用未透传用户）时兜底为系统操作人
     */
    private WebOperator fillOperator(WebOperator operator) {
        return Optional.ofNullable(operator).orElse(WebOperator.SYS);
    }
}
