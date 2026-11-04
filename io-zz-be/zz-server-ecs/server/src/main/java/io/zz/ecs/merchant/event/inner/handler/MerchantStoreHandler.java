package io.zz.ecs.merchant.event.inner.handler;

import io.zz.ecs.merchant.event.inner.MerchantEventCode;
import io.zz.ecs.merchant.event.inner.payload.MerchantStoreUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@MerchantStoreHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MerchantStoreHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        MerchantStoreUpsertedPayload payload = event.normalize(MerchantStoreUpsertedPayload.class);
        log.info("store upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MerchantEventCode.MERCHANT_STORE_UPSERTED, this::onEvent,
                "onEvent@MerchantStoreHandler");
    }
}
