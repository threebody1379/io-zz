package io.zz.ecs.order.processor.aftersale.common;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 发起退款（通用动作）：把售后单推进到 REFUNDING，并按成功收款记录逐笔向支付中心发起退款。
 * <p>
 * 准入由 {@link Action#allowedFrom} 区分：取消订单 / 仅退款在 APPROVED 发起，
 * 退货退款必须等 RETURNED（货已退回），换货不产生退款；类型自己的资金 / 收货校验通过
 * {@link AfterSaleTypeFlows} 下沉到各流程包（防重复出款、订单可退额度、退货已入库等）。
 * <p>
 * 退款单的 {@code bizNo} 固定写售后单号：支付侧按「支付单 + bizNo」幂等去重，
 * 退款成功事件也据此精确定位售后单（见 {@code OrderAfterSaleHandler#onRefundSucceeded}）。
 * 分次收款（定金 + 尾款）逐笔发起，累计成功退款金额收齐后才由回写动作置为 COMPLETED。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefundAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;
    private final AfterSaleTypeFlows flows;
    private final OrderPaymentMapper orderPaymentMapper;
    private final PayOrderService payOrderService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        BigDecimal amount = Optional.ofNullable(afterSale.getRefundAmount()).orElse(BigDecimal.ZERO);
        Zssert.check(amount.signum() > 0, ResultCode.INVALID_PARAMS,
                "售后单[{}]退款金额为 0，不能发起退款", afterSale.getAfterSaleNo());
        flows.of(afterSale.getType()).checkRefund(afterSale);

        List<OrderPayment> payments = orderPaymentMapper.selectList(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, afterSale.getOrderId())
                .eq(OrderPayment::getStatus, OrderPayment.Status.SUCCESS)
                .orderByAsc(OrderPayment::getId));
        Zssert.checkNotEmpty(payments, ResultCode.INVALID_PARAMS,
                "订单[{}]无成功收款记录，无法退款", afterSale.getOrderNo());
        String reason = Optional.ofNullable(param.getReason()).filter(StringUtils::isNotBlank)
                .orElse("售后单[" + afterSale.getAfterSaleNo() + "]退款");

        BigDecimal remaining = amount;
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
                            "bizNo", afterSale.getAfterSaleNo(),
                            "reason", reason))
                    .operator(context.getOperator())
                    .build());
            remaining = remaining.subtract(alloc);
        }
        Zssert.check(remaining.signum() <= 0, ResultCode.INVALID_PARAMS,
                "售后单[{}]退款金额[{}]超过订单可退额度，仍有[{}]未发起",
                afterSale.getAfterSaleNo(), amount, remaining);

        OrderAfterSaleService.AfterSaleDTO refunding = writer.advance(context,
                OrderAfterSale.builder().build(), OrderAfterSale.Status.REFUNDING, OrderLog.Action.REFUND,
                "售后单[" + afterSale.getAfterSaleNo() + "]发起退款 " + amount.toPlainString() + " 元");
        log.info("售后发起退款: afterSaleNo={}, type={}, amount={}",
                afterSale.getAfterSaleNo(), afterSale.getType(), amount);
        return ProcessResult.success(refunding,
                Map.of("refundAmount", amount, "bizNo", afterSale.getAfterSaleNo()));
    }

    @Data
    public static class Param {
        /** 退款原因（不传按售后单号生成） */
        private String reason;
    }
}
