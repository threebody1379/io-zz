package io.zz.infra.dict.event.inner.handler;

import io.zz.infra.dict.event.inner.DictEventCode;
import io.zz.infra.dict.event.inner.payload.DictValueUpsertedPayload;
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
public class DictValueHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        DictValueUpsertedPayload payload = event.normalize(DictValueUpsertedPayload.class);
        log.info("dict value upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(DictEventCode.DICT_VALUE_UPSERTED, this::onEvent, "onEvent@DictValueHandler");
    }
}
