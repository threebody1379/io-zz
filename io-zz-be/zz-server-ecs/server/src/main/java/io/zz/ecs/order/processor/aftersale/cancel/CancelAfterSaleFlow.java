package io.zz.ecs.order.processor.aftersale.cancel;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor.ProcessContext;
import io.zz.ecs.order.processor.aftersale.common.AfterSaleTypeFlow;
import io.zz.ecs.order.processor.aftersale.common.AfterSaleWriter;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderAfterSaleService.AfterSaleDTO;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;

/**
 * 取消订单售后流程（{@link OrderAfterSale.Type#CANCEL}）。
 * <p>
 * 取消由 {@code CancelOrderProcessor} 建单后自动走动作层：未付款（退款金额为 0）审核通过即完成；
 * 已付定金则停在 APPROVED，由通用 {@code REFUND} 动作向支付中心发起退款，退款成功事件回写完成。
 */
@Component
@RequiredArgsConstructor
public class CancelAfterSaleFlow implements AfterSaleTypeFlow {

    private final OrderAfterSaleService afterSaleService;

    @Override
    public OrderAfterSale.Type type() {
        return OrderAfterSale.Type.CANCEL;
    }

    /** 审核通过后：未付款取消无资金动作，直接推进到已完成；已付款的留给 REFUND 动作。 */
    @Override
    public AfterSaleDTO afterApproved(ProcessContext context, AfterSaleDTO approved, AfterSaleWriter writer) {
        BigDecimal amount = Optional.ofNullable(approved.getRefundAmount()).orElse(BigDecimal.ZERO);
        if (amount.signum() > 0) {
            return approved;
        }
        return writer.advance(context, OrderAfterSale.builder().build(), OrderAfterSale.Status.COMPLETED,
                OrderLog.Action.AFTER_SALE_COMPLETE,
                "取消订单无需退款，售后单[" + approved.getAfterSaleNo() + "]直接完成");
    }

    /** 发起退款前校验：同一订单不允许同时存在两张退款中 / 已完成的取消售后单，避免重复出款。 */
    @Override
    public void checkRefund(AfterSaleDTO afterSale) {
        boolean duplicated = afterSaleService.list(OrderAfterSaleService.ListReq.builder()
                        .orderId(afterSale.getOrderId())
                        .type(OrderAfterSale.Type.CANCEL)
                        .statuses(Set.of(OrderAfterSale.Status.REFUNDING, OrderAfterSale.Status.COMPLETED))
                        .limitSize(20)
                        .build())
                .stream().anyMatch(e -> !e.getId().equals(afterSale.getId()));
        Zssert.check(!duplicated, ResultCode.INVALID_PARAMS,
                "订单[{}]已有退款中或已完成的取消售后单，不能重复发起退款", afterSale.getOrderNo());
    }
}
