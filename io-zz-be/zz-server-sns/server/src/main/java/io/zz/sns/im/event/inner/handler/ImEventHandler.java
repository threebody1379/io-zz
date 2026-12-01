package io.zz.sns.im.event.inner.handler;

import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImGroupUpsertedPayload;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 内部 IM 事件消费：记录审计日志；群成员变更携带 tip 时补一条 SYSTEM 消息。
 * WS 推送走内存注册表，不依赖事件。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ImEventHandler {

    private final EventConsumer eventConsumer;
    private final ImMessageService messageService;

    public void onEvent(ImEventCode code, Event event, EventConsumer.Context context) {
        log.info("im event: {}", event);
        if (code != ImEventCode.IM_GROUP_MEMBERS_CHANGED) {
            return;
        }
        ImGroupUpsertedPayload payload = event.normalize(ImGroupUpsertedPayload.class);
        if (payload == null || StringUtils.isBlank(payload.getTip())
                || payload.getConversationId() == null) {
            return;
        }
        try {
            messageService.systemNotice(ImMessageService.SystemNoticeReq.builder()
                    .conversationId(payload.getConversationId())
                    .tip(payload.getTip())
                    .operator(WebOperator.builder()
                            .tenantId(payload.getTenantId())
                            .operatorId(payload.getOperatorId())
                            .operatorName(payload.getOperatorName())
                            .build())
                    .build());
        } catch (Exception e) {
            // 系统提示失败不影响成员变更主流程
            log.warn("im system notice failed: {}", payload.getTip(), e);
        }
    }

    @PostConstruct
    public void register() {
        for (ImEventCode code : ImEventCode.values()) {
            ImEventCode registered = code;
            eventConsumer.registerHandler(code,
                    (event, context) -> onEvent(registered, event, context),
                    "onEvent@ImEventHandler");
        }
    }
}
