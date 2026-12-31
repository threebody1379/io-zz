package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.processor.order.AbstractReverseOrderProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * 退货退款（订单动作）：创建 {@link OrderAfterSale.Type#RETURN_REFUND} 售后单 + 把订单置 {@code REFUNDING}。
 * <p>
 * 本动作<b>不发起实际退款</b>：审核、要求寄回、确认收货、实际退款依次由
 * {@code /order/after-sale/process} 的 APPROVE / WAITING_RETURN / RETURN / RETURNED / REFUND 完成，
 * 退款成功后由支付事件回写订单 {@code REFUNDED} 与售后单 {@code COMPLETED}。
 */
@Slf4j
@Component
public class ReturnOrderProcessor extends AbstractReverseOrderProcessor {

    private static final String DEFAULT_REASON = "用户申请退货退款";

    public ReturnOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                                OrderAfterSaleService afterSaleService, OrderPaymentMapper orderPaymentMapper) {
        super(orderService, orderLogService, afterSaleService, orderPaymentMapper);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderService.OrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        String reason = Optional.ofNullable(param.getReason())
                .filter(StringUtils::isNotBlank).orElse(DEFAULT_REASON);

        Order.Status fromStatus = order.getStatus();
        BigDecimal refundable = requireRefundable(order);
        BigDecimal requested = Optional.ofNullable(param.getRefundAmount())
                .filter(a -> a.signum() > 0).orElse(refundable);
        Zssert.check(requested.compareTo(refundable) <= 0, ResultCode.INVALID_PARAMS,
                "申请退款金额[%s]超过可退金额[%s]", requested, refundable);
        Zssert.check(hasSuccessfulPayment(order.getId()), ResultCode.INVALID_PARAMS,
                "订单[{}]无成功收款记录，不能发起退货退款", order.getOrderNo());

        List<OrderAfterSaleItem> items = snapshotItems(order, requested, false);
        OrderAfterSaleService.AfterSaleDTO afterSale = createAfterSale(order,
                OrderAfterSale.Type.RETURN_REFUND, param.getReasonType(), reason, items, null,
                context.getAction().getDesc(), operator);

        OrderService.OrderDTO updated = updateOrderStatus(order, Order.Status.REFUNDING,
                context.getAction().getDesc(), operator);
        recordApplyLog(updated, fromStatus, Order.Status.REFUNDING, afterSale, operator);
        log.info("订单发起退货退款: orderNo={}, afterSaleNo={}, amount={}",
                order.getOrderNo(), afterSale.getAfterSaleNo(), requested);
        return ProcessResult.success(updated, afterSaleData(afterSale));
    }

    /** 退货参数：不传金额默认整单剩余可退额度；原因类型由售后单字典约束。 */
    @Data
    public static class Param {
        private BigDecimal refundAmount;
        private OrderAfterSale.ReasonType reasonType;
        private String reason;
    }
}
