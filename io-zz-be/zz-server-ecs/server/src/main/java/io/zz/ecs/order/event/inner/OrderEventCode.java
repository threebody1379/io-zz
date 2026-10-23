package io.zz.ecs.order.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum OrderEventCode implements IEventCode {
    ORDER_UPSERTED("order-upserted", "订单变更"),
    ;

    private final String eventName;
    private final String desc;
}
