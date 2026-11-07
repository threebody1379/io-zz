package io.zz.ecs.order.processor.aftersale.refund;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.processor.aftersale.common.AfterSaleTypeFlow;
import io.zz.ecs.order.service.OrderAfterSaleService.AfterSaleDTO;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 仅退款售后流程（{@link OrderAfterSale.Type#REFUND}）。
 * <p>
 * 仅退款不寄回实物，审核通过即可发起退款；这里在发起时按订单最新资金事实复核一次，
 * 避免申请到审核之间订单已被其它售后单退完造成超退。
 */
@Component
@RequiredArgsConstructor
public class RefundOnlyAfterSaleFlow implements AfterSaleTypeFlow {

    private final OrderService orderService;

    @Override
    public OrderAfterSale.Type type() {
        return OrderAfterSale.Type.REFUND;
    }

    @Override
    public void checkRefund(AfterSaleDTO afterSale) {
        OrderService.OrderDTO order = orderService.list(OrderService.ListReq.builder()
                        .id(afterSale.getOrderId())
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("关联订单不存在"));
        Zssert.check(order.getStatus() != null && Order.Status.refundAllowedFrom().contains(order.getStatus()),
                ResultCode.INVALID_PARAMS, "订单[{}]状态[{}]不能发起仅退款",
                order.getOrderNo(), order.getStatus());
        BigDecimal paid = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO);
        BigDecimal refunded = Optional.ofNullable(order.getRefundAmount()).orElse(BigDecimal.ZERO);
        BigDecimal apply = Optional.ofNullable(afterSale.getRefundAmount()).orElse(BigDecimal.ZERO);
        Zssert.check(paid.subtract(refunded).compareTo(apply) >= 0, ResultCode.INVALID_PARAMS,
                "售后单[{}]申请退款[{}]超过订单剩余可退金额[{}]",
                afterSale.getAfterSaleNo(), apply, paid.subtract(refunded));
    }
}
