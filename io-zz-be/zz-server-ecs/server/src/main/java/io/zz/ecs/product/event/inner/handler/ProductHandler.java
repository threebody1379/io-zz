package io.zz.ecs.product.event.inner.handler;

import io.zz.ecs.product.event.inner.ProductEventCode;
import io.zz.ecs.product.event.inner.payload.ProductUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProductHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        ProductUpsertedPayload payload = event.normalize(ProductUpsertedPayload.class);
        log.info("product upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(ProductEventCode.PRODUCT_UPSERTED, this::onEvent, "onEvent@ProductHandler");
    }
}
