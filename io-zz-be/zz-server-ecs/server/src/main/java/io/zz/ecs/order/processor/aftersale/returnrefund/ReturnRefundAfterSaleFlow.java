package io.zz.ecs.order.processor.aftersale.returnrefund;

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
 * 退货退款售后流程（{@link OrderAfterSale.Type#RETURN_REFUND}）。
 * <p>
 * 必须先确认收到退货（RETURNED）才允许退款：{@code return_time} 由寄回 / 收货动作写入，
 * 作为「货已退回」的凭据；同时按订单最新资金事实复核可退额度。
 * <p>
 * 退货入库与库存联动目前尚无库存表，本流程只负责退款准入，实物入库由仓储侧后续接入，
 * 不在售后单上伪造库存流水。
 */
@Component
@RequiredArgsConstructor
public class ReturnRefundAfterSaleFlow implements AfterSaleTypeFlow {

    private final OrderService orderService;

    @Override
    public OrderAfterSale.Type type() {
        return OrderAfterSale.Type.RETURN_REFUND;
    }

    @Override
    public void checkRefund(AfterSaleDTO afterSale) {
        Zssert.checkNonNull(afterSale.getReturnTime(), ResultCode.INVALID_PARAMS,
                "售后单[{}]未登记寄回时间，须确认收到退货后才能退款", afterSale.getAfterSaleNo());
        OrderService.OrderDTO order = orderService.list(OrderService.ListReq.builder()
                        .id(afterSale.getOrderId())
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("关联订单不存在"));
        Zssert.check(order.getStatus() != null && Order.Status.refundAllowedFrom().contains(order.getStatus()),
                ResultCode.INVALID_PARAMS, "订单[{}]状态[{}]不能发起退货退款",
                order.getOrderNo(), order.getStatus());
        BigDecimal paid = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO);
        BigDecimal refunded = Optional.ofNullable(order.getRefundAmount()).orElse(BigDecimal.ZERO);
        BigDecimal apply = Optional.ofNullable(afterSale.getRefundAmount()).orElse(BigDecimal.ZERO);
        Zssert.check(paid.subtract(refunded).compareTo(apply) >= 0, ResultCode.INVALID_PARAMS,
                "售后单[{}]申请退款[{}]超过订单剩余可退金额[{}]",
                afterSale.getAfterSaleNo(), apply, paid.subtract(refunded));
    }
}
