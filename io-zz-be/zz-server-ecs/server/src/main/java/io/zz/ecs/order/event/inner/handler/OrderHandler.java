package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@OrderHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        OrderUpsertedPayload payload = event.normalize(OrderUpsertedPayload.class);
        log.info("order upserted: orderNo={}", payload.getNewValue() == null
                ? null : payload.getNewValue().getOrderNo());
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrderEventCode.ORDER_UPSERTED, this::onEvent,
                "onEvent@OrderHandler");
    }
}
