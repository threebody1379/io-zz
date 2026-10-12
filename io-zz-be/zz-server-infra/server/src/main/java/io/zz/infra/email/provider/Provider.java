package io.zz.infra.email.provider;

import com.google.common.io.BaseEncoding;
import lombok.*;
import org.springframework.core.io.ByteArrayResource;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface Provider {
    /**
     * 最大附件限制 5M
     */
    long MAX_ATTACHMENT_SIZE_LIMIT = 5 * 1024 * 1024;

    void send(Email email);

    void init(Map<String, Object> providerConfig);

    @NoArgsConstructor
    @AllArgsConstructor
    @Data
    @Builder
    class Email {
        private Set<String> recipients;
        private Set<String> ccMails;
        private String subject;
        private String content;
        private List<Attachment> attachments;

        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static final class Attachment {
            private String fileName;
            /**
             * base64 encoded data
             */
            @ToString.Exclude
            private String content;

            public ByteArrayResource getContentAsResource() {
                return new ByteArrayResource(BaseEncoding.base64().decode(content));
            }
        }
    }
}
