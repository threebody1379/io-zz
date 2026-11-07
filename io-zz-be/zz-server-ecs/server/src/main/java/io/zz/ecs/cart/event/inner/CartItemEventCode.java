package io.zz.ecs.cart.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 购物车域事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED）。
 */
@Getter
@AllArgsConstructor
public enum CartItemEventCode implements IEventCode {
    CART_ITEM_UPSERTED("cart-item-upserted", "购物车项变更"),
    ;

    private final String eventName;
    private final String desc;
}
