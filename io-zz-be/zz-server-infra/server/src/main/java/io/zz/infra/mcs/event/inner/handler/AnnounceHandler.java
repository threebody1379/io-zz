package io.zz.infra.mcs.event.inner.handler;

import io.zz.infra.mcs.event.inner.AnnounceEventCode;
import io.zz.infra.mcs.event.inner.payload.AnnounceUpsertedPayload;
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
public class AnnounceHandler {
    private final EventConsumer eventConsumer;

    public void onUpserted(Event event, EventConsumer.Context context) {
        AnnounceUpsertedPayload payload = event.normalize(AnnounceUpsertedPayload.class);
        log.info("announce upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(AnnounceEventCode.ANNOUNCE_UPSERTED, this::onUpserted, "onUpserted@AnnounceHandler");
    }
}
