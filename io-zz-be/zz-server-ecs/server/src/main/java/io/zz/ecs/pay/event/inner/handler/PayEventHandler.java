package io.zz.ecs.pay.event.inner.handler;

import io.zz.ecs.pay.event.inner.PayEventCode;
import io.zz.ecs.pay.event.inner.payload.PayOrderUpsertedPayload;
import io.zz.ecs.pay.event.inner.payload.PayRefundUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 支付中心事件消费入口：只做日志留痕，下游业务（订单状态、消息通知、对账）按需扩展。
 * <p>
 * 支付单 / 退款单的建单与状态流转统一通过 UPSERTED 事件广播，
 * 消费侧按 {@code newValue.status} 与 {@code oldValue.status} 判断是否为状态变更。
 * 退款单新建后的自动出款由 {@link PayRefundExecuteHandler} 消费同一事件驱动；
 * 渠道配置属于低频基础数据，变更不对外发事件。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayEventHandler {
    private final EventConsumer eventConsumer;

    public void onOrderUpserted(Event event, EventConsumer.Context context) {
        PayOrderUpsertedPayload payload = event.normalize(PayOrderUpsertedPayload.class);
        log.info("pay order upserted: payNo={}, {} -> {}",
                payload.getNewValue().getPayNo(),
                payload.getOldValue() == null ? null : payload.getOldValue().getStatus(),
                payload.getNewValue().getStatus());
    }

    public void onRefundUpserted(Event event, EventConsumer.Context context) {
        PayRefundUpsertedPayload payload = event.normalize(PayRefundUpsertedPayload.class);
        log.info("pay refund upserted: refundNo={}, {} -> {}",
                payload.getNewValue().getRefundNo(),
                payload.getOldValue() == null ? null : payload.getOldValue().getStatus(),
                payload.getNewValue().getStatus());
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(PayEventCode.PAY_ORDER_UPSERTED, this::onOrderUpserted, "onOrderUpserted@PayEventHandler");
        eventConsumer.registerHandler(PayEventCode.PAY_REFUND_UPSERTED, this::onRefundUpserted, "onRefundUpserted@PayEventHandler");
    }
}
