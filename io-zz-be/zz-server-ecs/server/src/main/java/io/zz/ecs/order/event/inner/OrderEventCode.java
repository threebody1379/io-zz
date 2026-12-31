package io.zz.ecs.order.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 订单域事件码。事件名小写中划线，常量名大写下划线 + 语义后缀。
 */
@Getter
@AllArgsConstructor
public enum OrderEventCode implements IEventCode {
    ORDER_UPSERTED("order-upserted", "订单变更"),
    ORDER_AFTER_SALE_UPSERTED("order-after-sale-upserted", "售后单变更"),
    ;

    private final String eventName;
    private final String desc;
}
