package io.zz.ecs.merchant.event.inner.handler;

import io.zz.ecs.merchant.event.inner.MerchantEventCode;
import io.zz.ecs.merchant.event.inner.payload.MerchantUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@MerchantHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MerchantHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        MerchantUpsertedPayload payload = event.normalize(MerchantUpsertedPayload.class);
        log.info("merchant upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MerchantEventCode.MERCHANT_UPSERTED, this::onEvent,
                "onEvent@MerchantHandler");
    }
}
