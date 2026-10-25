package io.zz.ecs.pay.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 支付中心领域事件码。
 */
@Getter
@AllArgsConstructor
public enum PayEventCode implements IEventCode {
    PAY_ORDER_UPSERTED("pay-order-upserted", "支付订单变更（含状态流转）"),
    PAY_REFUND_UPSERTED("pay-refund-upserted", "支付退款单变更（含状态流转）"),
    ;

    private final String eventName;
    private final String desc;
}
