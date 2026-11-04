package io.zz.ecs.merchant.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 商户域事件码。事件名小写中划线，常量名大写下划线 + 语义后缀。
 */
@Getter
@AllArgsConstructor
public enum MerchantEventCode implements IEventCode {
    MERCHANT_UPSERTED("merchant-upserted", "商户变更"),
    MERCHANT_STORE_UPSERTED("store-upserted", "门店变更"),
    ;

    private final String eventName;
    private final String desc;
}
