package io.zz.infra.config.event.inner.handler;

import io.zz.infra.config.event.inner.ConfigEventCode;
import io.zz.infra.config.event.inner.payload.ConfigUpsertedPayload;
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
public class ConfigHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        ConfigUpsertedPayload payload = event.normalize(ConfigUpsertedPayload.class);
        log.info("config upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(ConfigEventCode.CONFIG_UPSERTED, this::onEvent, "onEvent@ConfigHandler");
    }
}
