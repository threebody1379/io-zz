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
    /**
     * 支付成功：状态首次推进到 SUCCESS 时单独广播的语义事件。
     * <p>
     * 单独一个事件码而不是让下游解析 UPSERTED 的状态前后值：事件消费者按事件码注册，
     * 同一事件码只能有一个 handler（后注册覆盖先注册），下游业务必须用独立事件码订阅。
     */
    PAY_ORDER_PAID("pay-order-paid", "支付成功"),
    PAY_REFUND_UPSERTED("pay-refund-upserted", "支付退款单变更（含状态流转）"),
    /**
     * 退款成功：退款单状态首次推进到 SUCCESS 时单独广播的语义事件。
     * <p>
     * 同 {@code PAY_ORDER_PAID} 的原因：一个事件码只能挂一个 handler，下游业务（订单退款回写）
     * 必须用独立事件码订阅，不能去解析 {@code PAY_REFUND_UPSERTED} 的状态前后值。
     */
    PAY_REFUND_SUCCEEDED("pay-refund-succeeded", "支付退款成功"),
    ;

    private final String eventName;
    private final String desc;
}
