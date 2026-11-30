package io.zz.sns.im.event.inner.handler;

import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 内部 IM 事件消费：首版只记日志，供审计与后续扩展；WS 推送走内存注册表，不依赖事件。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ImEventHandler {

    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        log.info("im event: {}", event);
    }

    @PostConstruct
    public void register() {
        for (ImEventCode code : ImEventCode.values()) {
            eventConsumer.registerHandler(code, this::onEvent, "onEvent@ImEventHandler");
        }
    }
}
