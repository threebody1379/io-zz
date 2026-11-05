package io.zz.ecs.order.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.enums.Currency;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

/**
 * 订单收款回写：把支付中心的成功收款落到 {@code order_payment}，并据此推进订单主表状态。
 * <p>
 * 金额口径：{@code paid_amount} 按 {@code order_payment} 汇总，不做自增累加（避免重复回写把金额算多）；
 * 状态口径：只在订单仍待支付时推进（PENDING → PARTIAL_PAID / PAID），已发货等后续状态不被回退。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderPayServiceImpl implements OrderPayService {

    private final OrderService orderService;
    private final OrderLogService orderLogService;
    private final PayOrderQueryService payOrderQueryService;
    private final OrderPaymentMapper orderPaymentMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void handlePaid(String payNo) {
        Zssert.checkStringNotEmpty(payNo, "支付单号不能为空");

        PayOrderQueryService.PayOrderDTO payOrder = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                        .payNo(payNo)
                        .needChannel(true)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (payOrder == null) {
            log.warn("支付成功回写跳过：支付单不存在, payNo={}", payNo);
            return;
        }
        // 非订单业务（如充值）由各自业务消费，订单侧不处理
        if (!BIZ_TYPE_ORDER.equalsIgnoreCase(payOrder.getBizType()) || StringUtils.isBlank(payOrder.getBizNo())) {
            return;
        }
        if (payOrder.getStatus() != PayOrder.Status.SUCCESS) {
            log.warn("支付成功回写跳过：支付单状态[{}], payNo={}", payOrder.getStatus(), payNo);
            return;
        }
        // 幂等：order_payment.pay_no 唯一，MQ 重复投递 / 重复通知不再重复记账
        if (orderPaymentMapper.selectCount(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getPayNo, payNo)) > 0) {
            log.info("支付成功回写幂等跳过: payNo={}", payNo);
            return;
        }

        OrderService.OrderDTO order = findOrder(payOrder.getBizNo());
        if (order == null) {
            log.warn("支付成功回写跳过：业务订单不存在, payNo={}, orderNo={}", payNo, payOrder.getBizNo());
            return;
        }

        BigDecimal amount = Optional.ofNullable(payOrder.getPaidAmount())
                .orElseGet(() -> Optional.ofNullable(payOrder.getAmount()).orElse(BigDecimal.ZERO));
        LocalDateTime payTime = Optional.ofNullable(payOrder.getPayTime()).orElseGet(LocalDateTime::now);
        recordPayment(order, payOrder, amount, payTime);

        // 已终态的订单（重复支付 / 迟到的支付通知）只落收款记录并告警，不改主表状态
        if (Optional.ofNullable(order.getStatus()).map(Order.Status::isFinal).orElse(false)) {
            log.warn("订单[{}]已终态又收到支付成功，仅记录收款待人工处理: payNo={}, amount={}",
                    order.getOrderNo(), payNo, amount);
            return;
        }

        // 已收金额按成功收款记录汇总（避免自增累加带来的重复计数）
        BigDecimal paidAmount = orderPaymentMapper.selectList(Wrappers.<OrderPayment>lambdaQuery()
                        .select(OrderPayment::getAmount)
                        .eq(OrderPayment::getOrderId, order.getId())
                        .last("limit 10000"))
                .stream()
                .map(OrderPayment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean fullyPaid = paidAmount.compareTo(Optional.ofNullable(order.getPayAmount()).orElse(BigDecimal.ZERO)) >= 0;

        Order.Status targetStatus = Optional.ofNullable(order.getStatus())
                .map(s -> s.isWaitPay() ? (fullyPaid ? Order.Status.PAID : Order.Status.PARTIAL_PAID) : s)
                .orElse(fullyPaid ? Order.Status.PAID : Order.Status.PARTIAL_PAID);

        Order update = Order.builder()
                .id(order.getId())
                .paidAmount(paidAmount)
                .payStatus(fullyPaid ? Order.PayStatus.PAID : Order.PayStatus.PARTIAL)
                .build();
        if (targetStatus != order.getStatus()) {
            update.setStatus(targetStatus);
            if (targetStatus == Order.Status.PAID) {
                update.setPayTime(payTime);
            }
        }
        orderService.upsert(OrderService.UpsertReq.builder()
                .order(update)
                .paymentWriteback(true)
                .scene("支付成功回写")
                .operator(WebOperator.SYS)
                .build());

        recordLog(order, targetStatus, amount, payTime, payNo);
    }

    /**
     * 收款明细：只记成功收款，支付过程态（未支付 / 支付中 / 失败 / 关闭）留在支付中心。
     */
    private void recordPayment(OrderService.OrderDTO order, PayOrderQueryService.PayOrderDTO payOrder,
                               BigDecimal amount, LocalDateTime payTime) {
        OrderPayment.ChannelType channelType = toChannelType(payOrder);
        orderPaymentMapper.insert(OrderPayment.builder()
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .payNo(payOrder.getPayNo())
                .channelType(channelType)
                .channelCode(Optional.ofNullable(payOrder.getChannelCode()).orElse(""))
                .payScene(payOrder.getPayScene())
                .merchantId(payOrder.getMerchantId())
                .storeId(payOrder.getStoreId())
                .payMethod(toPayMethod(channelType))
                .status(OrderPayment.Status.SUCCESS)
                .amount(amount)
                .refundAmount(BigDecimal.ZERO)
                .currency(Optional.ofNullable(order.getCurrency()).orElse(Currency.CNY))
                .channelOrderNo(Optional.ofNullable(payOrder.getChannelOrderNo()).orElse(""))
                .payTime(payTime)
                .orgId(order.getOrgId())
                .orgName(order.getOrgName())
                .creator(WebOperator.SYS.getOperatorName())
                .creatorId(WebOperator.SYS.getOperatorId())
                .modifier(WebOperator.SYS.getOperatorName())
                .modifierId(WebOperator.SYS.getOperatorId())
                .build());
    }

    /**
     * 订单日志：append-only，记录支付回写这一状态流转。
     */
    private void recordLog(OrderService.OrderDTO order, Order.Status toStatus, BigDecimal amount,
                           LocalDateTime payTime, String payNo) {
        orderLogService.record(OrderLogService.RecordReq.builder()
                .refType(OrderLog.RefType.ORDER)
                .refId(order.getId())
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .action(OrderLog.Action.PAY)
                .fromStatus(order.getStatus())
                .toStatus(toStatus)
                .content("支付成功 " + amount.toPlainString() + " 元，支付单 " + payNo)
                .logTime(payTime)
                .operator(WebOperator.SYS)
                .build());
    }

    private OrderService.OrderDTO findOrder(String orderNo) {
        return orderService.list(OrderService.ListReq.builder()
                        .orderNo(orderNo)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
    }

    private OrderPayment.ChannelType toChannelType(PayOrderQueryService.PayOrderDTO payOrder) {
        String type = Optional.ofNullable(payOrder.getChannel())
                .map(PayChannelService.PayChannelDTO::getType)
                .map(PayChannel.Type::name)
                .orElse(null);
        if (type == null) {
            return null;
        }
        try {
            return OrderPayment.ChannelType.valueOf(type);
        } catch (IllegalArgumentException e) {
            log.warn("未知支付渠道类型: {}", type);
            return null;
        }
    }

    /**
     * 支付方式：外部渠道按渠道类型映射，微信 / 支付宝 / 银联与支付方式同名；其它（含 MOCK）归 OTHER。
     */
    private OrderPayment.PayMethod toPayMethod(OrderPayment.ChannelType channelType) {
        if (channelType == null) {
            return OrderPayment.PayMethod.OTHER;
        }
        return switch (channelType) {
            case WECHAT -> OrderPayment.PayMethod.WECHAT;
            case ALIPAY -> OrderPayment.PayMethod.ALIPAY;
            case UNIONPAY -> OrderPayment.PayMethod.UNIONPAY;
            case CASH -> OrderPayment.PayMethod.CASH;
            default -> OrderPayment.PayMethod.OTHER;
        };
    }
}
