package io.zz.infra.email.api;

import io.zz.support.common.web.WebOperator;
import jakarta.validation.constraints.NotEmpty;
import lombok.*;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Map;
import java.util.Set;

@HttpExchange("lb://infra-server/email")
public interface EmailApi {

    @PostExchange("/async-send")
    void asyncSend(@RequestBody SendReq sendReq);

    /**
     * 同步发送对应二维码等场景
     */
    @PostExchange("/sync-send")
    void syncSend(@RequestBody SendReq sendReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        @NotEmpty(message = "邮件编码不难为空")
        private String code;

        private String subject;

        /**
         * 收件人, 可以为空, 为空时使用rule默认的收件人
         */
        private Set<String> recipients;
        private Set<String> ccMails;

        private Map<String, Object> params;
        private List<Attachment> attachments;

        /**
         * 业务类型
         */
        private String bizType;
        /**
         * 业务自定义key, 用于限流等
         */
        private String bizNo;

        private WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @ToString
    final class Attachment {
        private String fileName;

        private String content;
    }
}
