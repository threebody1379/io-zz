package io.zz.infra.email.service.impl;

import com.google.common.base.Splitter;
import io.zz.infra.InfraResultCode;
import io.zz.infra.email.api.EmailApi;
import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.entity.EmailRule;
import io.zz.infra.email.provider.Provider;
import io.zz.infra.email.service.EmailLogService;
import io.zz.infra.email.service.EmailProviderService;
import io.zz.infra.email.service.EmailRuleService;
import io.zz.infra.email.service.EmailService;
import io.zz.infra.email.service.content.EmailContentBuilder;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.limiter.RateLimiter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.StringSubstitutor;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailServiceImpl implements EmailService {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final EmailLogService emailLogService;
    private final EmailRuleService emailRuleService;
    private final EmailProviderService emailProviderService;
    private final ApplicationContext applicationContext;

    @Override
    public void enqueue(SendReq req) {
        EmailApi.SendReq param = req.getEmail();
        Zssert.checkNonNull(param, "邮件参数不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(param.getCode(), "邮件规则编码不能为空");

        // 按规则编码查询邮件规则（规则 + 限流器，带缓存）
        EmailRuleService.RateLimitedEmailRule limited = emailRuleService.getRateLimitedByCode(param.getCode());
        EmailRuleService.EmailRuleDTO rule = limited.getRule();

        // 组装渲染参数：注入时间戳等通用参数，便于模板使用
        Map<String, Object> renderParams = new HashMap<>();
        renderParams.put("_timestamp", TIME_FORMATTER.format(LocalDateTime.now()));
        if (!CollectionUtils.isEmpty(param.getParams())) {
            renderParams.putAll(param.getParams());
        }

        Set<String> recipients = getRecipients(param, rule);
        Zssert.checkNotEmpty(recipients, InfraResultCode.EMAIL_RECIPIENTS_NOT_EXIST);

        // 发送频率限制：按规则编码 + 收件人限流（limitRule 为空表示不限流）
        RateLimiter rateLimiter = limited.getRateLimiter();
        if (rateLimiter != null) {
            for (String recipient : recipients) {
                Zssert.isTrue(rateLimiter.tryAcquire(recipient), "邮件发送频率超限: " + recipient);
            }
        }

        EmailLog emailLog = EmailLog.builder()
                .ruleId(rule.getId())
                .ruleCode(rule.getCode())
                .subject(buildSubject(param, rule, renderParams))
                .recipients(String.join(",", recipients))
                .ccMails(String.join(",", Optional.ofNullable(param.getCcMails()).orElse(Set.of())))
                .content(buildContent(rule, renderParams))
                .params(param.getParams())
                .attachments(toLogAttachments(param.getAttachments()))
                .status(EmailLog.Status.PENDING)
                .bizType(param.getBizType())
                .bizNo(param.getBizNo())
                .build();

        EmailLogService.EmailLogDTO upserted = emailLogService.upsert(EmailLogService.UpsertReq.builder()
                .log(emailLog)
                .enableFeatures(req.getEnableFeatures())
                .disableFeatures(req.getDisableFeatures())
                .scene(req.getScene())
                .operator(req.getOperator())
                .build()).getLog();

        // 同步发送场景：入队后立即发送
        if (EmailLog.Feature.SYNC.isEnabled(upserted.getFeature())) {
            send(upserted.getId());
        }
    }

    @Override
    public void send(Long id) {
        EmailLogService.EmailLogDTO emailLog = emailLogService.list(EmailLogService.ListReq.builder()
                        .id(id)
                        .limitSize(1)
                        .build()).stream()
                .findFirst()
                .orElseThrow(InfraResultCode.EMAIL_LOG_NOT_EXIST::toException);

        // 幂等：已发送不再发送；发送失败且未标记可重试的直接结束
        if (emailLog.getStatus() == EmailLog.Status.SENT
                || (emailLog.getStatus() == EmailLog.Status.FAILED
                && !EmailLog.Feature.NEED_RETRY.isEnabled(emailLog.getFeature()))) {
            return;
        }

        EmailRuleService.EmailRuleDTO rule = getRule(emailLog);
        EmailProviderService.EmailProviderVO providerVO = emailProviderService.getByCode(rule.getProviderCode())
                .orElseThrow(InfraResultCode.EMAIL_PROVIDER_NOT_EXIST::toException);

        Set<String> recipients = splitEmails(emailLog.getRecipients());
        Zssert.checkNotEmpty(recipients, InfraResultCode.EMAIL_RECIPIENTS_NOT_EXIST);

        // 标记发送中
        updateStatus(emailLog, EmailLog.Status.SENDING);

        Provider.Email email = Provider.Email.builder()
                .recipients(recipients)
                .ccMails(splitEmails(emailLog.getCcMails()))
                .subject(StringUtils.defaultString(emailLog.getSubject()))
                .content(StringUtils.defaultString(emailLog.getContent()))
                .build();
        if (!CollectionUtils.isEmpty(emailLog.getAttachments())) {
            email.setAttachments(emailLog.getAttachments().stream()
                    .map(e -> Provider.Email.Attachment.builder()
                            .fileName(e.getFileName())
                            .content(e.getContent())
                            .build())
                    .collect(Collectors.toList()));
        }

        try {
            providerVO.getProvider().send(email);
        } catch (Exception e) {
            log.error("send email failed. logId={}, subject={}, error={}", id, emailLog.getSubject(), e.getMessage());
            updateStatus(emailLog, EmailLog.Status.FAILED);
            return;
        }
        updateStatus(emailLog, EmailLog.Status.SENT);
    }

    /**
     * 查询发送所需的规则：优先使用 log 冗余的规则ID，历史数据无 ID 时按规则编码查询
     */
    private EmailRuleService.EmailRuleDTO getRule(EmailLogService.EmailLogDTO log) {
        // 优先按 log 冗余的规则ID精确查询，历史数据无 ID 时按规则编码走缓存查询
        if (log.getRuleId() != null) {
            return emailRuleService.list(EmailRuleService.ListReq.builder()
                            .id(log.getRuleId())
                            .limitSize(1)
                            .build()).stream()
                    .findFirst()
                    .orElseThrow(InfraResultCode.EMAIL_RULE_NOT_EXIST::toException);
        }
        return emailRuleService.getRateLimitedByCode(log.getRuleCode()).getRule();
    }

    private void updateStatus(EmailLogService.EmailLogDTO log, EmailLog.Status status) {
        emailLogService.upsert(EmailLogService.UpsertReq.builder()
                .log(EmailLog.builder().id(log.getId()).status(status).build())
                .scene("邮件发送状态更新:" + status.getDesc())
                .operator(WebOperator.SYS)
                .build());
    }

    /**
     * 收件人优先取调用方入参，为空时使用规则默认收件人
     */
    private Set<String> getRecipients(EmailApi.SendReq param, EmailRuleService.EmailRuleDTO rule) {
        if (!CollectionUtils.isEmpty(param.getRecipients())) {
            return param.getRecipients();
        }
        return splitEmails(rule.getDefaultRecipients());
    }

    private Set<String> splitEmails(String emails) {
        return Set.copyOf(Splitter.on(",").omitEmptyStrings().trimResults()
                .splitToList(StringUtils.defaultString(emails)));
    }

    private List<EmailLog.Attachment> toLogAttachments(List<EmailApi.Attachment> attachments) {
        if (CollectionUtils.isEmpty(attachments)) {
            return null;
        }
        return attachments.stream()
                .map(e -> EmailLog.Attachment.builder()
                        .fileName(e.getFileName())
                        .content(e.getContent())
                        .build())
                .collect(Collectors.toList());
    }

    /**
     * 构建邮件正文：按规则配置的内容构建器渲染模板
     */
    protected String buildContent(EmailRule rule, Map<String, Object> params) {
        EmailContentBuilder builder;
        try {
            builder = applicationContext.getBean(rule.getContentBuilder(), EmailContentBuilder.class);
        } catch (NoSuchBeanDefinitionException e) {
            throw InfraResultCode.EMAIL_BUILD_ERROR.toException("未找到内容构建器:" + rule.getContentBuilder());
        }
        return builder.build(rule, params);
    }

    /**
     * 构建邮件主题：调用方未传 subject 时使用规则默认主题，支持 ${key} 占位符替换
     */
    protected String buildSubject(EmailApi.SendReq param, EmailRule rule, Map<String, Object> params) {
        String fullSubject = StringUtils.defaultIfBlank(param.getSubject(), rule.getDefaultSubject());
        if (CollectionUtils.isEmpty(params)) {
            return fullSubject;
        }
        return new StringSubstitutor(params).replace(fullSubject);
    }
}
