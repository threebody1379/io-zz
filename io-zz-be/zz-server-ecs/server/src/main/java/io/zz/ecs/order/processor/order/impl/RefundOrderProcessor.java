package io.zz.ecs.order.processor.order.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.processor.order.AbstractOrderProcessor;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 发起退款：对订单已收款按可退额度向支付中心发起退款，订单置 {@code REFUNDING}。
 * <p>
 * 退款单由支付单派生（{@code PayOrderProcessor.Action.REFUND}），渠道出款与退款成功回写由支付中心驱动；
 * 退款成功后通过 {@code PAY_REFUND_SUCCEEDED} 事件回写订单 {@code refund_amount} / 状态（见 {@code OrderRefundHandler}），
 * 本动作只负责「发起」与订单状态前置。
 * <p>
 * 允许多笔分次退款：每次在剩余可退额度内扣减；同一业务退款单号（bizNo）支付侧做幂等去重，
 * 未传 bizNo 时沿用订单号（整单退场景）。
 */
@Slf4j
@Component
public class RefundOrderProcessor extends AbstractOrderProcessor {

    private final PayOrderService payOrderService;
    private final OrderPaymentMapper orderPaymentMapper;

    public RefundOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                               PayOrderService payOrderService, OrderPaymentMapper orderPaymentMapper) {
        super(orderService, orderLogService);
        this.payOrderService = payOrderService;
        this.orderPaymentMapper = orderPaymentMapper;
    }

    @Override
    public OrderProcessor.ProcessResult process(OrderProcessor.ProcessContext context) {
        context.check();
        OrderService.OrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);

        Order.Status fromStatus = order.getStatus();
        Zssert.checkNonNull(fromStatus, ResultCode.INVALID_PARAMS, "订单[{}]状态为空，不能退款", order.getOrderNo());
        // 终态（已完成 / 已取消 / 已关闭 / 已退款）不再接受退款
        Zssert.check(!fromStatus.isFinal(), ResultCode.INVALID_PARAMS,
                "订单[{}]已终态[{}]，不能退款", order.getOrderNo(), fromStatus.getDesc());
        // 仅已收款（含部分支付）可退；未付齐的订单应先取消而非退款
        Zssert.check(fromStatus.isPaid() && fromStatus != Order.Status.PARTIAL_PAID,
                ResultCode.INVALID_PARAMS, "订单[{}]当前状态[{}]不能退款，请先取消", order.getOrderNo(), fromStatus.getDesc());

        BigDecimal paidAmount = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO);
        BigDecimal refundedAmount = Optional.ofNullable(order.getRefundAmount()).orElse(BigDecimal.ZERO);
        BigDecimal refundable = paidAmount.subtract(refundedAmount);
        Zssert.check(refundable.signum() > 0, ResultCode.INVALID_PARAMS,
                "订单[{}]无可退金额（已收 %s，已退 %s）", order.getOrderNo(), paidAmount, refundedAmount);

        // 退款金额：未传则退全部可退额度；传了必须为正且不超可退额度
        BigDecimal requested = Optional.ofNullable(param.getRefundAmount())
                .filter(a -> a.signum() > 0)
                .orElse(refundable);
        Zssert.check(requested.compareTo(refundable) <= 0, ResultCode.INVALID_PARAMS,
                "退款金额[%s]超过可退金额[%s]", requested, refundable);

        String bizNo = Optional.ofNullable(param.getBizNo()).filter(s -> !s.isBlank()).orElse(order.getOrderNo());
        String reason = Optional.ofNullable(param.getReason()).filter(s -> !s.isBlank()).orElse("用户申请退款");

        // 按成功收款记录（可能多笔：定金 + 尾款 / 组合支付）分摊退款，逐笔向支付中心发起
        List<OrderPayment> payments = orderPaymentMapper.selectList(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, order.getId())
                .eq(OrderPayment::getStatus, OrderPayment.Status.SUCCESS)
                .orderByAsc(OrderPayment::getId));
        Zssert.check(!payments.isEmpty(), ResultCode.INVALID_PARAMS, "订单[{}]无成功收款记录，无法退款", order.getOrderNo());

        BigDecimal remaining = requested;
        for (OrderPayment payment : payments) {
            if (remaining.signum() <= 0) {
                break;
            }
            BigDecimal payRefundable = Optional.ofNullable(payment.getAmount()).orElse(BigDecimal.ZERO)
                    .subtract(Optional.ofNullable(payment.getRefundAmount()).orElse(BigDecimal.ZERO));
            BigDecimal alloc = remaining.min(payRefundable);
            if (alloc.signum() <= 0) {
                continue;
            }
            payOrderService.process(PayOrderService.ProcessReq.builder()
                    .action(PayOrderProcessor.Action.REFUND)
                    .payNo(payment.getPayNo())
                    .params(Map.of(
                            "refundAmount", alloc,
                            "bizNo", bizNo,
                            "reason", reason))
                    .operator(context.getOperator())
                    .build());
            remaining = remaining.subtract(alloc);
        }
        Zssert.check(remaining.signum() <= 0, ResultCode.INVALID_PARAMS,
                "退款金额[%s]超过可退金额[%s]", requested, refundable);

        // 发起退款即进入退款中（CAS 不在此处校验，upsert 不限制状态跳转；订单未终态已前置校验）
        OrderService.OrderDTO refunded = orderService.upsert(OrderService.UpsertReq.builder()
                .order(Order.builder()
                        .id(order.getId())
                        .status(Order.Status.REFUNDING)
                        .build())
                .scene(context.getAction().getDesc())
                .operator(context.getOperator())
                .build()).getOrder();

        recordLog(refunded, OrderLog.Action.REFUND, fromStatus, Order.Status.REFUNDING,
                "发起退款 " + requested.toPlainString() + " 元，退款单业务号 " + bizNo, context.getOperator());

        log.info("订单发起退款: orderNo={}, requested={}, bizNo={}", order.getOrderNo(), requested, bizNo);
        return OrderProcessor.ProcessResult.success(refunded, Map.of("refundAmount", requested, "bizNo", bizNo));
    }

    /**
     * 退款参数：退款金额 / 退款单业务号 / 原因。金额不传默认退全单剩余可退额度。
     */
    @Data
    public static class Param {
        /** 退款金额（不传则退全部可退额度，不得超过可退额度） */
        private BigDecimal refundAmount;
        /** 业务退款单号（支付侧幂等去重；不传沿用订单号，适用于整单退） */
        private String bizNo;
        /** 退款原因 */
        private String reason;
    }
}
