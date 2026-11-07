package io.zz.ecs.order.processor.aftersale.exchange;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor.ProcessContext;
import io.zz.ecs.order.processor.aftersale.common.AfterSaleTypeFlow;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService.AfterSaleDTO;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 换货售后流程（{@link OrderAfterSale.Type#EXCHANGE}）。
 * <p>
 * 换货不改变金额，交付物是一张「免支付换货单」：
 * <ul>
 *     <li>0 元换货单由订单动作 {@code EXCHANGE} 在申请换货时生成，单号随建单写入
 *         {@code exchange_order_no}；审核阶段（{@link #approvePatch}）仅对未带单号的历史
 *         / 手工申请补建，此时换货单仍是待支付、不触发履约；</li>
 *     <li>确认收到退货后由 {@link ExchangeSendAfterSaleProcessor} 调用
 *         {@link #activateExchangeOrder} 把 0 元换货单确认为已支付，
 *         由既有 {@code ORDER_UPSERTED → FulfillExecutor} 链路自动发出新货，售后单随即完成。</li>
 * </ul>
 * 这样换货单不会卡在 30 分钟支付超时，也无需重新收款。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExchangeAfterSaleFlow implements AfterSaleTypeFlow {

    private final OrderService orderService;

    @Override
    public OrderAfterSale.Type type() {
        return OrderAfterSale.Type.EXCHANGE;
    }

    /**
     * 换货单由订单动作 {@code EXCHANGE} 在建售后单时预生成并写入 {@code exchangeOrderNo}。
     * 这里只对历史 / 手工 APPLY（未带换货单号）的售后单补建，避免重复生成新订单。
     */
    @Override
    public OrderAfterSale approvePatch(ProcessContext context, AfterSaleDTO afterSale) {
        OrderAfterSale patch = AfterSaleTypeFlow.super.approvePatch(context, afterSale);
        if (StringUtils.isBlank(afterSale.getExchangeOrderNo())) {
            patch.setExchangeOrderNo(createExchangeOrder(context, afterSale));
        }
        return patch;
    }

    /** 换货不产生退款；Action 准入已拦截，这里再兜一层防止流程被误串用。 */
    @Override
    public void checkRefund(AfterSaleDTO afterSale) {
        throw ResultCode.INVALID_PARAMS.toException("换货售后不发起退款");
    }

    /** 生成免支付换货单，返回换货订单号。 */
    public String createExchangeOrder(ProcessContext context, AfterSaleDTO afterSale) {
        List<OrderAfterSaleItem> items = Optional.ofNullable(afterSale.getItems()).orElse(List.of());
        Zssert.checkNotEmpty(items, ResultCode.INVALID_PARAMS, "换货售后单[{}]无明细，不能生成换货单",
                afterSale.getAfterSaleNo());
        List<Map<String, Object>> exchangeItems = items.stream().map(item -> {
            Long skuId = Optional.ofNullable(item.getExchangeSkuId()).orElse(item.getSkuId());
            Integer quantity = Optional.ofNullable(item.getExchangeQuantity()).orElse(item.getQuantity());
            Zssert.checkNonNull(skuId, ResultCode.INVALID_PARAMS, "换货明细缺少目标 SKU");
            Zssert.check(quantity != null && quantity > 0, ResultCode.INVALID_PARAMS,
                    "换货明细[{}]数量必须大于 0", skuId);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("skuId", skuId);
            row.put("quantity", quantity);
            row.put("remark", "售后单 " + afterSale.getAfterSaleNo() + " 换货");
            return row;
        }).toList();

        OrderProcessor.ProcessResult result = orderService.process(OrderService.ProcessReq.builder()
                .action(OrderProcessor.Action.EXCHANGE_CREATE)
                .id(afterSale.getOrderId())
                .params(Map.of(
                        "items", exchangeItems,
                        "free", true,
                        "remark", "售后单[" + afterSale.getAfterSaleNo() + "]换货，免支付"))
                .operator(context.getOperator())
                .build());
        Zssert.check(result.getOrder() != null, ResultCode.INVALID_PARAMS, "换货单生成失败");
        String exchangeOrderNo = result.getOrder().getOrderNo();
        log.info("换货售后生成免支付换货单: afterSaleNo={}, exchangeOrderNo={}",
                afterSale.getAfterSaleNo(), exchangeOrderNo);
        return exchangeOrderNo;
    }

    /**
     * 换货发货：把 0 元换货单从待支付确认为已支付，触发既有履约链路发出新货。
     * <p>
     * 幂等：换货单已是款项齐备 / 履约态时直接跳过。0 元单不需要收款记录，
     * 用 {@code paymentWriteback=true} 复用订单资金的唯一回写入口，避免另开一条改状态旁路。
     */
    public void activateExchangeOrder(String exchangeOrderNo, WebOperator operator) {
        Zssert.checkStringNotEmpty(exchangeOrderNo, "换货订单号不能为空，请先在审核通过动作中生成换货单");
        OrderService.OrderDTO exchangeOrder = orderService.list(OrderService.ListReq.builder()
                        .orderNo(exchangeOrderNo)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("换货单不存在"));
        Order.Status status = exchangeOrder.getStatus();
        if (status != null && status.isPaid()) {
            return;
        }
        Zssert.check(Optional.ofNullable(exchangeOrder.getPayAmount()).orElse(BigDecimal.ZERO).signum() == 0,
                ResultCode.INVALID_PARAMS, "换货单[{}]不是 0 元免支付订单，不能直接确认发货", exchangeOrderNo);
        Zssert.check(status == Order.Status.PENDING, ResultCode.INVALID_PARAMS,
                "换货单[{}]状态[{}]不能确认发货", exchangeOrderNo, status);

        orderService.upsert(OrderService.UpsertReq.builder()
                .order(Order.builder()
                        .id(exchangeOrder.getId())
                        .status(Order.Status.PAID)
                        .payStatus(Order.PayStatus.PAID)
                        .paidAmount(BigDecimal.ZERO)
                        .payTime(LocalDateTime.now())
                        .build())
                .paymentWriteback(true)
                .scene("换货发货：确认免支付换货单")
                .operator(operator)
                .build());
    }
}
