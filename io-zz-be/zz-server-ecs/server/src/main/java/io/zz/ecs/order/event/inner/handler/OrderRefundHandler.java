package io.zz.ecs.order.event.inner.handler;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.pay.entity.PayOrder;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 订单退款回写：消费支付侧 {@code PAY_REFUND_SUCCEEDED} 事件，把退款结果收敛到订单。
 * <p>
 * 支付侧退款单成功只表达「这笔退款成功」，订单侧的退款金额 / 状态由本处理器根据支付单权威值收敛：
 * 每张成功收款记录（order_payment）的退款金额直接对齐其支付单的已退金额（幂等，不累计），
 * 订单 {@code refund_amount} 取全部收款记录之和；据此推进 {@code pay_status} 与订单状态
 * （全额退 → REFUNDED，部分退 → 保持 REFUNDING + PARTIAL_REFUNDED）。
 * <p>
 * 仅处理 {@code bizType=ORDER} 的退款（充值等其它业务退款不在此回写）；事件重复投递安全（只按权威值 set）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderRefundHandler {
    private final EventConsumer eventConsumer;
    private final OrderService orderService;
    private final OrderLogService orderLogService;
    private final PayOrderQueryService payOrderQueryService;
    private final OrderPaymentMapper orderPaymentMapper;

    @Transactional(rollbackFor = Throwable.class)
    public void onRefundSucceeded(Event event, EventConsumer.Context context) {
        PayRefundSucceededPayload payload = event.normalize(PayRefundSucceededPayload.class);
        if (payload.getRefund() == null) {
            return;
        }
        // 非订单业务退款（如充值）不回写订单
        if (!Objects.equals(payload.getRefund().getBizType(), OrderPayService.BIZ_TYPE_ORDER)) {
            return;
        }
        PayOrderQueryService.PayOrderDTO payOrder = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                        .payNo(payload.getRefund().getPayNo())
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (payOrder == null || !Objects.equals(payOrder.getBizType(), OrderPayService.BIZ_TYPE_ORDER)
                || payOrder.getBizNo() == null) {
            log.warn("退款成功回写跳过：支付单缺失或非订单业务, payNo={}", payload.getRefund().getPayNo());
            return;
        }
        final String orderNo = payOrder.getBizNo();
        OrderService.OrderDTO order = orderService.list(OrderService.ListReq.builder()
                        .orderNo(orderNo)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (order == null) {
            log.warn("退款成功回写跳过：订单不存在, orderNo={}", orderNo);
            return;
        }
        // 已退款终态：不再重复处理（防止重复事件反复写）
        if (order.getStatus() == Order.Status.REFUNDED) {
            return;
        }
        // 取消订单为终态且不可再写；其退款事实由取消售后单承载，这里跳过订单回写
        if (order.getStatus() == Order.Status.CANCELLED) {
            log.info("取消订单退款不写订单，由售后单承载: orderNo={}, payNo={}", orderNo, payOrder.getPayNo());
            return;
        }

        // 收款记录的退款金额对齐支付单权威值（幂等），再汇总到订单
        OrderPayment orderPayment = orderPaymentMapper.selectOne(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getPayNo, payOrder.getPayNo()));
        if (orderPayment == null) {
            log.warn("退款成功回写跳过：订单收款记录不存在, orderNo={}, payNo={}", orderNo, payOrder.getPayNo());
            return;
        }
        BigDecimal payRefundAmount = Optional.ofNullable(payOrder.getRefundAmount()).orElse(BigDecimal.ZERO);
        // 只增不减：并发 / 乱序事件携带的旧权威值不能覆盖已回写的更大金额
        orderPaymentMapper.update(null, Wrappers.<OrderPayment>lambdaUpdate()
                .eq(OrderPayment::getId, orderPayment.getId())
                .lt(OrderPayment::getRefundAmount, payRefundAmount)
                .set(OrderPayment::getRefundAmount, payRefundAmount));

        List<OrderPayment> payments = orderPaymentMapper.selectList(Wrappers.<OrderPayment>lambdaQuery()
                .select(OrderPayment::getRefundAmount)
                .eq(OrderPayment::getOrderId, order.getId())
                .last("limit 10000"));
        BigDecimal totalRefund = payments.stream()
                .map(OrderPayment::getRefundAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal payAmount = Optional.ofNullable(order.getPayAmount()).orElse(BigDecimal.ZERO);
        boolean fullyRefunded = totalRefund.compareTo(payAmount) >= 0;
        Order.Status toStatus = order.getStatus();
        if (fullyRefunded && order.getStatus() == Order.Status.REFUNDING) {
            toStatus = Order.Status.REFUNDED;
        }
        Order update = Order.builder()
                .id(order.getId())
                .refundAmount(totalRefund)
                .payStatus(fullyRefunded ? Order.PayStatus.REFUNDED : Order.PayStatus.PARTIAL_REFUNDED)
                .status(toStatus)
                .build();
        orderService.upsert(OrderService.UpsertReq.builder()
                .order(update)
                .paymentWriteback(true)
                .scene("退款成功回写")
                .operator(WebOperator.SYS)
                .build());

        Order.Status fromStatus = order.getStatus();
        orderLogService.record(OrderLogService.RecordReq.builder()
                .refType(OrderLog.RefType.ORDER)
                .refId(order.getId())
                .orderId(order.getId())
                .orderNo(orderNo)
                .action(OrderLog.Action.REFUND)
                .fromStatus(fromStatus)
                .toStatus(toStatus)
                .content("退款成功 " + payRefundAmount.toPlainString() + " 元，累计退款 " + totalRefund.toPlainString() + " 元")
                .operator(WebOperator.SYS)
                .build());
        log.info("订单退款成功回写: orderNo={}, payNo={}, refund={}, totalRefund={}, toStatus={}",
                orderNo, payOrder.getPayNo(), payRefundAmount, totalRefund, toStatus);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(PayEventCode.PAY_REFUND_SUCCEEDED, this::onRefundSucceeded,
                "onRefundSucceeded@OrderRefundHandler");
    }
}
