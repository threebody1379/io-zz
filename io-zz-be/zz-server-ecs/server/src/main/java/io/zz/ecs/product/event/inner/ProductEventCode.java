package io.zz.ecs.product.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ProductEventCode implements IEventCode {
    PRODUCT_UPSERTED("product-upserted", "商品变更"),
    ;

    private final String eventName;
    private final String desc;
}
