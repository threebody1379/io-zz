package io.zz.ecs.cart.event.inner.handler;

import io.zz.ecs.cart.event.inner.CartItemEventCode;
import io.zz.ecs.cart.event.inner.payload.CartItemUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@CartItemHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CartItemHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        CartItemUpsertedPayload payload = event.normalize(CartItemUpsertedPayload.class);
        log.info("cart item upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(CartItemEventCode.CART_ITEM_UPSERTED, this::onEvent, "onEvent@CartItemHandler");
    }
}
