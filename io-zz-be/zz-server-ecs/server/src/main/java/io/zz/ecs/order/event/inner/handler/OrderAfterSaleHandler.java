package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderAfterSaleUpsertedPayload;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.event.inner.PayEventCode;
import io.zz.ecs.pay.event.inner.payload.PayRefundSucceededPayload;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayRefundQueryService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 售后单事件入口：
 * <ul>
 *   <li>{@code ORDER_AFTER_SALE_UPSERTED}：留痕（审核 / 寄回等下游动作在售后动作层完成）；</li>
 *   <li>{@code PAY_REFUND_SUCCEEDED}：把退款结果收敛到「退款中」的售后单，回填累计实际退款金额，
 *       收齐申请金额后推进到 COMPLETED。</li>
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
    private final PayRefundQueryService payRefundQueryService;

    public void onAfterSaleUpserted(Event event, EventConsumer.Context context) {
        OrderAfterSaleUpsertedPayload payload = event.normalize(OrderAfterSaleUpsertedPayload.class);
        log.info("order after sale upserted: afterSaleNo={}, {} -> {}",
                payload.getNewValue() == null ? null : payload.getNewValue().getAfterSaleNo(),
                payload.getOldValue() == null ? null : payload.getOldValue().getStatus(),
                payload.getNewValue() == null ? null : payload.getNewValue().getStatus());
    }

    /**
     * 退款成功：定位「退款中」的售后单并回写累计实退金额。
     * <p>
     * 售后 {@code REFUND} 动作把退款单 {@code bizNo} 写成售后单号，支付侧按「支付单 + bizNo」幂等，
     * 因此可按单号精确定位；兼容历史退款（{@code bizNo = 订单号}）时退回按支付单反查订单号。
     * <p>
     * 退款类售后（取消 / 仅退款 / 退货退款）都在这里收敛，不再只处理取消订单；
     * 订单侧退款回写由 {@code OrderRefundHandler} 负责，两者互不覆盖（取消订单在订单侧被跳过）。
     */
    public void onRefundSucceeded(Event event, EventConsumer.Context context) {
        PayRefundSucceededPayload payload = event.normalize(PayRefundSucceededPayload.class);
        PayRefundQueryService.PayRefundDTO refund = payload == null ? null : payload.getRefund();
        if (refund == null || !Objects.equals(refund.getBizType(), OrderPayService.BIZ_TYPE_ORDER)) {
            return;
        }

        List<OrderAfterSaleService.AfterSaleDTO> sales = findRefundingAfterSales(refund);
        if (sales.isEmpty()) {
            return;
        }
        // 累计值取支付侧权威事实：同一 bizNo 下所有成功退款单之和，重复 / 乱序事件都不会重复累加
        BigDecimal total = totalRefunded(refund.getBizNo(), refund.getRefundAmount());
        for (OrderAfterSaleService.AfterSaleDTO sale : sales) {
            afterSaleService.completeRefund(sale.getId(), total, refund.getRefundNo(), WebOperator.SYS);
        }
    }

    private List<OrderAfterSaleService.AfterSaleDTO> findRefundingAfterSales(
            PayRefundQueryService.PayRefundDTO refund) {
        String bizNo = refund.getBizNo();
        if (StringUtils.isNotBlank(bizNo) && bizNo.startsWith(OrderAfterSale.AFTER_SALE_NO_PREFIX)) {
            return afterSaleService.list(OrderAfterSaleService.ListReq.builder()
                    .afterSaleNo(bizNo)
                    .statuses(Set.of(OrderAfterSale.Status.REFUNDING))
                    .limitSize(10)
                    .build());
        }
        // 历史退款单 bizNo 是订单号：按支付单反查订单号，查该订单下退款中的退款类售后单
        PayOrderQueryService.PayOrderDTO payOrder = payOrderQueryService.list(
                        PayOrderQueryService.ListReq.builder()
                                .payNo(refund.getPayNo())
                                .limitSize(1)
                                .build())
                .stream().findFirst().orElse(null);
        if (payOrder == null || payOrder.getBizNo() == null) {
            return List.of();
        }
        return afterSaleService.list(OrderAfterSaleService.ListReq.builder()
                .orderNo(payOrder.getBizNo())
                .types(Set.of(OrderAfterSale.Type.CANCEL, OrderAfterSale.Type.REFUND,
                        OrderAfterSale.Type.RETURN_REFUND))
                .statuses(Set.of(OrderAfterSale.Status.REFUNDING))
                .limitSize(10)
                .build());
    }

    /** 同一业务退款单号下累计成功退款金额；查不到退款单时退回本次事件金额。 */
    private BigDecimal totalRefunded(String bizNo, BigDecimal eventAmount) {
        if (StringUtils.isBlank(bizNo)) {
            return Optional.ofNullable(eventAmount).orElse(BigDecimal.ZERO);
        }
        BigDecimal total = payRefundQueryService.list(PayRefundQueryService.ListReq.builder()
                        .bizNo(bizNo)
                        .status(PayRefund.Status.SUCCESS)
                        .limitSize(200)
                        .build())
                .stream()
                .map(PayRefund::getRefundAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.signum() > 0 ? total : Optional.ofNullable(eventAmount).orElse(BigDecimal.ZERO);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrderEventCode.ORDER_AFTER_SALE_UPSERTED, this::onAfterSaleUpserted,
                "onAfterSaleUpserted@OrderAfterSaleHandler");
        eventConsumer.registerHandler(PayEventCode.PAY_REFUND_SUCCEEDED, this::onRefundSucceeded,
                "onRefundSucceeded@OrderAfterSaleHandler");
    }
}
