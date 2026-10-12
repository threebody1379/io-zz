package io.zz.infra.email.provider.stmp;

import com.google.common.base.Preconditions;
import com.google.common.collect.Sets;
import io.zz.infra.InfraResultCode;
import io.zz.infra.email.provider.Provider;
import io.zz.support.common.json.JsonUtil;
import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeUtility;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMailMessage;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.io.UnsupportedEncodingException;
import java.util.*;
import java.util.stream.Collectors;

import static org.springframework.beans.factory.config.BeanDefinition.SCOPE_PROTOTYPE;

@Slf4j
@Scope(value = SCOPE_PROTOTYPE)
@Component
public class DefaultProvider implements Provider {
    private JavaMailSenderImpl javaMailSender;
    private Config config;

    @Override
    public void send(Email email) {
        MimeMailMessage emailMessage = createEmailMessage(email.getRecipients(), email.getCcMails(), email.getSubject(),
                email.getContent(), email.getAttachments());

        try {
            javaMailSender.send(emailMessage.getMimeMessage());
        } catch (MailSendException e) {
            // 发送失败可能是因为存在部分无效的邮箱（例如收件人邮箱被注销、屏蔽），此时需要剔除无效邮箱后重试，避免影响整个邮件的发送
            retrySend(email, e);
        }
    }

    private void retrySend(Email email, MailSendException e) {
        // 从MailSendException中获取错误的收件人邮件地址
        Set<String> invalidRecipients = e.getFailedMessages().values().stream()
                .filter(exception -> SendFailedException.class.isAssignableFrom(exception.getClass()))
                .map(exception -> ((SendFailedException) exception).getInvalidAddresses())
                .filter(Objects::nonNull)
                .flatMap(Arrays::stream)
                .map(Address::toString)
                .collect(Collectors.toSet());

        if (invalidRecipients.isEmpty()) {
            log.error("send email failed config={}, email={}", config, email, e);
            throw e;
        }

        Set<String> validRecipients = Sets.difference(email.getRecipients(), invalidRecipients);
        log.warn("send email failed caused by some invalid recipients:{}, will retry with the valid recipients:{}, email={}", invalidRecipients, validRecipients, email);
        if (validRecipients.isEmpty()) {
            throw e;
        }
        MimeMailMessage retryMessage = createEmailMessage(validRecipients, email.getCcMails(), email.getSubject(), email.getContent(), email.getAttachments());
        javaMailSender.send(retryMessage.getMimeMessage());
    }

    @Override
    public void init(Map<String, Object> providerConfig) {
        // 记录原始的hash, 避免每次都解析
        config = JsonUtil.toObject(JsonUtil.toJsonString(providerConfig), Config.class);
        javaMailSender = createSender(config);
        // 解决附件名称太长(测试时超过 12 个字符)附件发送错误
        System.setProperty("mail.mime.splitlongparameters", "false");
    }


    JavaMailSenderImpl createSender(Config config) {
        JavaMailSenderImpl javaMailSender = new JavaMailSenderImpl();
        javaMailSender.setDefaultEncoding("UTF-8");

        Properties properties = new Properties();
        if (!CollectionUtils.isEmpty(config.properties)) {
            config.properties.entrySet().forEach(e -> properties.setProperty(e.getKey(), e.getValue()));
        }
        javaMailSender.setJavaMailProperties(properties);

        javaMailSender.setHost(config.getHost());
        javaMailSender.setPort(config.getPort());
        javaMailSender.setUsername(config.getUsername());
        javaMailSender.setPassword(config.getPassword());
        return javaMailSender;
    }

    MimeMailMessage createEmailMessage(Set<String> recipients, Set<String> ccMails,
                                       String subject, String content,
                                       List<Email.Attachment> attachments) {
        Preconditions.checkState(javaMailSender != null);

        try {
            MimeMessageHelper message = new MimeMessageHelper(javaMailSender.createMimeMessage(), true);
            final MimeMailMessage mailMessage = new MimeMailMessage(message);
            mailMessage.setTo(recipients.toArray(new String[0]));
            mailMessage.setSentDate(new Date());
            // 解决标题出现空格
            mailMessage.setSubject(MimeUtility.encodeText(subject, null, "B"));
            mailMessage.setFrom(config.getDisplayName());
            if (!CollectionUtils.isEmpty(ccMails)) {
                mailMessage.setCc(ccMails.toArray(new String[0]));
            }

            Multipart multipart = mailMessage.getMimeMessageHelper().getMimeMultipart();
            MimeBodyPart messageBodyPart = new MimeBodyPart();
            messageBodyPart.setContent(content, "text/html;charset=utf-8");
            multipart.addBodyPart(messageBodyPart);

            if (CollectionUtils.isEmpty(attachments)) {
                return mailMessage;
            }

            long totalSize = assembleAttachments(mailMessage, attachments);
            if (totalSize > MAX_ATTACHMENT_SIZE_LIMIT) {
                long limit = MAX_ATTACHMENT_SIZE_LIMIT / 1024 / 1024;
                long total = totalSize / 1024 / 1024;
                log.warn("exceed email attachment size limit subject = {}, toList = {}, attachment limit = {} MB, total = {} MB",
                        subject, JsonUtil.toJsonString(recipients), limit, total);
            }
            return mailMessage;
        } catch (Exception e) {
            log.error("create email error, subject = {}, toList = {}, content = {}, hasAttachment = {}",
                    subject, String.join(",", recipients), content, !CollectionUtils.isEmpty(attachments), e);
            throw InfraResultCode.EMAIL_SEND_ERROR.toException("创建邮件错误", e);
        }
    }

    private long assembleAttachments(MimeMailMessage mailMessage, List<Email.Attachment> attachments) throws MessagingException {
        long totalSize = 0;
        for (Email.Attachment attachment : attachments) {
            ByteArrayResource resource = attachment.getContentAsResource();
            totalSize += resource.contentLength();
            try {
                // 解决文件名出现空格
                String filename = MimeUtility.encodeText(attachment.getFileName(), null, "B");
                mailMessage.getMimeMessageHelper().addAttachment(filename, resource);
            } catch (UnsupportedEncodingException | MessagingException e) {
                throw InfraResultCode.EMAIL_SEND_ERROR.toException("不支持的编码");
            }
        }
        return totalSize;
    }

    @AllArgsConstructor
    @Data
    @Builder
    @NoArgsConstructor
    final static class Config {
        /**
         * 记录上次config的hash. 通过检测它来判断config发生了变化
         */
        String host;
        @Builder.Default
        Integer port = 25;
        String username;
        String password;
        String displayName;
        Map<String, String> properties;
    }
}
