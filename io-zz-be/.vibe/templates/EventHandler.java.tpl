package io.zz.infra.xxx.event.inner.handler;

import io.zz.infra.xxx.event.inner.XxxEventCode;
import io.zz.infra.xxx.event.inner.payload.XxxUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@XxxHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class XxxHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        XxxUpsertedPayload payload = event.normalize(XxxUpsertedPayload.class);
        log.info("xxx upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(XxxEventCode.XXX_UPSERTED, this::onEvent, "onEvent@XxxHandler");
    }
}
