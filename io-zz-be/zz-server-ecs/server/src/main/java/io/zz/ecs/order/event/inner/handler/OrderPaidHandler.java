package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.event.inner.PayEventCode;
import io.zz.ecs.pay.event.inner.payload.PayOrderUpsertedPayload;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 支付成功回写订单：订阅支付中心的 {@code PAY_ORDER_PAID}（状态首次推进到 SUCCESS 时广播），
 * 只处理 {@code bizType=ORDER} 的支付单。
 * <p>
 * 这里订阅语义事件 {@code PAY_ORDER_PAID} 而不是 {@code PAY_ORDER_UPSERTED}：
 * 下游只需「支付成功」这一事实，不必解析支付单的全量字段变更。
 * <p>
 * 幂等：MQ 可能重复投递，回写侧按 {@code order_payment.pay_no} 唯一约束兜底；
 * 消费失败向上抛出，由 MQ 重试。handler 别名固定格式 "onEvent@OrderPaidHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderPaidHandler {
    private final EventConsumer eventConsumer;
    private final OrderPayService orderPayService;

    public void onEvent(Event event, EventConsumer.Context context) {
        PayOrderUpsertedPayload payload = event.normalize(PayOrderUpsertedPayload.class);
        PayOrderQueryService.PayOrderDTO newValue = payload.getNewValue();
        if (newValue == null || !OrderPayService.BIZ_TYPE_ORDER.equalsIgnoreCase(newValue.getBizType())) {
            return;
        }
        if (newValue.getStatus() != PayOrder.Status.SUCCESS) {
            return;
        }
        log.info("收到支付成功事件: payNo={}, orderNo={}, amount={}",
                newValue.getPayNo(), newValue.getBizNo(), newValue.getPaidAmount());
        try {
            orderPayService.handlePaid(newValue.getPayNo());
        } catch (Exception e) {
            log.error("订单支付成功回写失败: payNo={}, orderNo={}", newValue.getPayNo(), newValue.getBizNo(), e);
            throw e;
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(PayEventCode.PAY_ORDER_PAID, this::onEvent,
                "onEvent@OrderPaidHandler");
    }
}
