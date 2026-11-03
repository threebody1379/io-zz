package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderAfterSaleUpsertedPayload;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.pay.event.inner.PayEventCode;
import io.zz.ecs.pay.event.inner.payload.PayRefundSucceededPayload;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 售后单事件入口：
 * <ul>
 *   <li>{@code ORDER_AFTER_SALE_UPSERTED}：留痕（审核 / 寄回等下游动作在售后动作层完成）；</li>
 *   <li>{@code PAY_REFUND_SUCCEEDED}：取消订单售后单退款成功时，把「退款中」的售后单回写为
 *       {@link OrderAfterSale.Status#COMPLETED}（回填实际退款金额与退款单号）。</li>
 * </ul>
 * 消费逻辑必须幂等（MQ 可能重复投递）；handler 别名固定格式 "onXxx@OrderAfterSaleHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderAfterSaleHandler {
    private final EventConsumer eventConsumer;
    private final OrderAfterSaleService afterSaleService;
    private final PayOrderQueryService payOrderQueryService;

    public void onAfterSaleUpserted(Event event, EventConsumer.Context context) {
        OrderAfterSaleUpsertedPayload payload = event.normalize(OrderAfterSaleUpsertedPayload.class);
        log.info("order after sale upserted: afterSaleNo={}, {} -> {}",
                payload.getNewValue() == null ? null : payload.getNewValue().getAfterSaleNo(),
                payload.getOldValue() == null ? null : payload.getOldValue().getStatus(),
                payload.getNewValue() == null ? null : payload.getNewValue().getStatus());
    }

    /**
     * 退款成功：定位该订单下处于「退款中」的取消订单售后单，回写实际退款金额 / 退款单号并完成。
     * <p>
     * 订单侧退款回写由 {@code OrderRefundHandler} 负责，但取消订单为终态、其退款事实由售后单承载，
     * 两处互不覆盖。
     */
    public void onRefundSucceeded(Event event, EventConsumer.Context context) {
        PayRefundSucceededPayload payload = event.normalize(PayRefundSucceededPayload.class);
        if (payload.getRefund() == null) {
            return;
        }
        // 非订单业务退款（如充值）不处理
        if (!Objects.equals(payload.getRefund().getBizType(), OrderPayService.BIZ_TYPE_ORDER)) {
            return;
        }
        PayOrderQueryService.PayOrderDTO payOrder = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                        .payNo(payload.getRefund().getPayNo())
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (payOrder == null || payOrder.getBizNo() == null) {
            return;
        }
        List<OrderAfterSaleService.AfterSaleDTO> sales = afterSaleService.list(
                OrderAfterSaleService.ListReq.builder()
                        .orderNo(payOrder.getBizNo())
                        .type(OrderAfterSale.Type.CANCEL)
                        .statuses(Set.of(OrderAfterSale.Status.REFUNDING))
                        .limitSize(10)
                        .build());
        for (OrderAfterSaleService.AfterSaleDTO sale : sales) {
            afterSaleService.completeRefund(sale.getId(),
                    payload.getRefund().getRefundAmount(),
                    payload.getRefund().getRefundNo(),
                    WebOperator.SYS);
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrderEventCode.ORDER_AFTER_SALE_UPSERTED, this::onAfterSaleUpserted,
                "onAfterSaleUpserted@OrderAfterSaleHandler");
        eventConsumer.registerHandler(PayEventCode.PAY_REFUND_SUCCEEDED, this::onRefundSucceeded,
                "onRefundSucceeded@OrderAfterSaleHandler");
    }
}
