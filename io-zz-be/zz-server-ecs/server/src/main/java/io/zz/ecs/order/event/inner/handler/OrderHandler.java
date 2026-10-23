package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        OrderUpsertedPayload payload = event.normalize(OrderUpsertedPayload.class);
        log.info("order upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrderEventCode.ORDER_UPSERTED, this::onEvent, "onEvent@OrderHandler");
    }
}
