package io.zz.infra.config.event.inner.handler;

import io.zz.infra.config.event.inner.ConfigEventCode;
import io.zz.infra.config.event.inner.payload.ConfigValueUpsertedPayload;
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
public class ConfigValueHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        ConfigValueUpsertedPayload payload = event.normalize(ConfigValueUpsertedPayload.class);
        log.info("config value upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(ConfigEventCode.CONFIG_VALUE_UPSERTED, this::onEvent, "onEvent@ConfigValueHandler");
    }
}
