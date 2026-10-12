package io.zz.infra.email.service;

import io.zz.infra.email.api.EmailApi;
import io.zz.infra.email.entity.EmailLog;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

public interface EmailService {

    /**
     * 保存到log
     */
    void enqueue(SendReq req);

    /**
     * 将log发出去 并更新状态
     */
    void send(Long id);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        EmailApi.SendReq email;

        Set<EmailLog.Feature> enableFeatures;
        Set<EmailLog.Feature> disableFeatures;

        String scene;
        private WebOperator operator;
    }
}
