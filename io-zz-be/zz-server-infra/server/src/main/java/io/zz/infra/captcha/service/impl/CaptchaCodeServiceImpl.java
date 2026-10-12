package io.zz.infra.captcha.service.impl;

import com.google.common.base.Strings;
import io.zz.infra.InfraResultCode;
import io.zz.infra.captcha.entity.Captcha;
import io.zz.infra.captcha.entity.CaptchaRule;
import io.zz.infra.captcha.service.CaptchaCodeService;
import io.zz.infra.captcha.service.CaptchaRuleService;
import io.zz.infra.captcha.service.CaptchaService;
import io.zz.infra.email.api.EmailApi;
import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.service.EmailService;
import io.zz.infra.sms.api.SmsApi;
import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.service.SmsService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 验证码 发送/校验：
 * <ul>
 *     <li>send：读取规则 → 生成 code → 作废同(规则+收件人)旧 PENDING（保证同一时刻至多一条待校验）→ 落库 → 按通道分发</li>
 *     <li>verify：取该(规则+收件人)最新待校验记录，先判过期、再比对 code，正确则置 USED（一次性）</li>
 * </ul>
 * 短信/邮件只负责"送达"，实际是否收到以短信消息/邮件日志状态为准；这里仅保证配置与入队校验通过。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaCodeServiceImpl implements CaptchaCodeService {
    private final CaptchaService captchaService;
    private final CaptchaRuleService captchaRuleService;
    private final SmsService smsService;
    private final EmailService emailService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public SendResp send(SendReq req) {
        Zssert.checkNonNull(req, "发送验证码参数不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(req.getRuleCode(), "验证码规则编码(ruleCode)不能为空");
        Zssert.checkStringNotEmpty(req.getRecipient(), "接收方(recipient)不能为空");

        CaptchaRuleService.RateLimitedCaptchaRule limitedRule = captchaRuleService.getRatelLimitedByCode(req.getRuleCode());
        Zssert.isTrue(limitedRule.getRule().getStatus() == EnableEnum.ENABLE, "规则已禁用");

        if (limitedRule.getRateLimiter() != null) {
            Zssert.isTrue(limitedRule.getRateLimiter().tryAcquire(req.getRecipient()), "验证码发送频率超限");
        }

        CaptchaRuleService.CaptchaRuleDTO rule = limitedRule.getRule();

        String code = req.getCode();
        if (Strings.isNullOrEmpty(code)) {
            int digit = Optional.ofNullable(rule.getDigit()).orElse(6);
            code = RandomStringUtils.secure().nextNumeric(digit);
        }
        long expireSeconds = Optional.ofNullable(rule.getExpireSeconds()).orElse(300L);
        LocalDateTime expireTime = LocalDateTime.now().plusSeconds(expireSeconds);

        Zssert.isTrue(rule.getType().getValidator().test(req.getRecipient()), "收件人不合法");

        // 作废旧的待校验验证码，保证同一(规则+收件人)同一时刻至多一条待校验
        captchaService.list(CaptchaService.ListReq.builder()
                        .ruleCode(rule.getCode())
                        .recipient(req.getRecipient())
                        .statuses(Set.of(Captcha.Status.PENDING))
                        .limitSize(200)
                        .build())
                .forEach(e -> updateStatus(e, Captcha.Status.EXPIRED, "验证码重发作废旧验证码", req.getOperator()));

        // 落库（状态 PENDING，记录 code，供校验追溯）
        CaptchaService.CaptchaDTO created = captchaService.upsert(CaptchaService.UpsertReq.builder()
                .captcha(Captcha.builder()
                        .ruleCode(rule.getCode())
                        .recipient(req.getRecipient())
                        .status(Captcha.Status.PENDING)
                        .code(code)
                        .expireTime(expireTime)
                        .build())
                .scene("发送验证码:" + rule.getCode())
                .operator(req.getOperator())
                .build()).getCaptcha();

        // 渲染参数：自动注入 code，业务可携带其它占位符参数
        Map<String, Object> sendParams = new HashMap<>();
        sendParams.put("code", code);
        if (!CollectionUtils.isEmpty(req.getParams())) {
            sendParams.putAll(req.getParams());
        }

        if (rule.getType() == CaptchaRule.Type.SMS) {
            smsService.enqueue(SmsApi.SendReq.builder()
                            .code(rule.getTemplateCode())
                            .mobiles(List.of(req.getRecipient()))
                            .params(sendParams)
                            .bizType(req.getBizType())
                            .bizNo(req.getBizNo())
                            .operator(req.getOperator())
                            .build(),
                    Set.of(SmsMsg.Feature.SYNC),
                    "发送验证码短信:" + rule.getCode());
        } else if (rule.getType() == CaptchaRule.Type.EMAIL) {
            emailService.enqueue(EmailService.SendReq.builder()
                    .email(EmailApi.SendReq.builder()
                            .code(rule.getTemplateCode())
                            .recipients(Set.of(req.getRecipient()))
                            .params(sendParams)
                            .bizType(req.getBizType())
                            .bizNo(req.getBizNo())
                            .operator(req.getOperator())
                            .build())
                    .enableFeatures(Set.of(EmailLog.Feature.SYNC))
                    .scene("发送验证码邮件:" + rule.getCode())
                    .operator(req.getOperator())
                    .build());
        } else if (rule.getType() == CaptchaRule.Type.EMPTY) {
            // 不发送：仅生成并落库验证码（无通道分发），供后续 verify 校验
        } else {
            throw InfraResultCode.CAPTCHA_SEND_ERROR.toException("不支持的验证码通道: " + rule.getType());
        }

        return SendResp.builder()
                .id(created.getId())
                .ruleCode(created.getRuleCode())
                .recipient(created.getRecipient())
                .expireTime(created.getExpireTime())
                .expireSeconds(expireSeconds)
                // 明文随响应返回，便于调用方自行送达/校验（含 SMS/EMAIL/EMPTY 所有通道）
                .code(code)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void verify(VerifyReq req) {
        Zssert.checkNonNull(req, "校验验证码参数不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(req.getRuleCode(), "验证码规则编码(ruleCode)不能为空");
        Zssert.checkStringNotEmpty(req.getRecipient(), "接收方(recipient)不能为空");
        Zssert.checkStringNotEmpty(req.getCode(), "验证码(code)不能为空");

        // 最新一条该(规则+收件人)的待校验验证码
        CaptchaService.CaptchaDTO captcha = captchaService.list(CaptchaService.ListReq.builder()
                        .ruleCode(req.getRuleCode())
                        .recipient(req.getRecipient())
                        .statuses(Set.of(Captcha.Status.PENDING))
                        .limitSize(200)
                        .build()).stream()
                .max(Comparator.comparingLong(Captcha::getId))
                .orElse(null);

        if (captcha == null) {
            throw InfraResultCode.CAPTCHA_NOT_EXIST.toException("请先获取验证码");
        }

        // 过期校验：过期则顺手置为 EXPIRED 终态
        if (captcha.getExpireTime() == null || !captcha.getExpireTime().isAfter(LocalDateTime.now())) {
            updateStatus(captcha, Captcha.Status.EXPIRED, "验证码校验时发现已过期", req.getOperator());
            throw InfraResultCode.CAPTCHA_CODE_EXPIRED.toException();
        }

        if (!req.getCode().trim().equals(captcha.getCode())) {
            throw InfraResultCode.CAPTCHA_CODE_ERROR.toException();
        }

        // 校验通过：一次性置 USED
        updateStatus(captcha, Captcha.Status.USED, "验证码校验通过", req.getOperator());
    }

    private void updateStatus(CaptchaService.CaptchaDTO captcha, Captcha.Status status, String scene, WebOperator operator) {
        captchaService.upsert(CaptchaService.UpsertReq.builder()
                .captcha(Captcha.builder()
                        .id(captcha.getId())
                        .status(status)
                        .build())
                .scene(scene)
                .operator(operator)
                .build());
    }
}
