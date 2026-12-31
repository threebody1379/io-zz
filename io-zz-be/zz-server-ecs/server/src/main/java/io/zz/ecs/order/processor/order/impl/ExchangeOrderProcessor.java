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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 换货申请（订单动作）：创建 {@link OrderAfterSale.Type#EXCHANGE} 售后单 + 生成 0 元免支付换货单。
 * <p>
 * 订单侧修改由本动作一次完成：换货单（新订单）在此生成并把单号写入售后单 {@code exchangeOrderNo}，
 * 原订单资金 / 履约状态不变，只留一条操作日志。
 * 后续审核通过、要求寄回、确认收货、换货发货（激活换货单并触发履约）全部由
 * {@code OrderAfterSaleProcessor} 推进，本动作不再参与。
 */
@Slf4j
@Component
public class ExchangeOrderProcessor extends AbstractReverseOrderProcessor {

    private static final String DEFAULT_REASON = "用户申请换货";

    public ExchangeOrderProcessor(OrderService orderService, OrderLogService orderLogService,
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
        Zssert.check(fromStatus != null && Order.Status.refundAllowedFrom().contains(fromStatus),
                ResultCode.INVALID_PARAMS, "订单[{}]当前状态[{}]不能申请换货",
                order.getOrderNo(), fromStatus == null ? "空" : fromStatus.getDesc());

        // 售后明细：默认同款同数量；指定 exchangeSkuId 时按目标 SKU 换（数量缺省沿用原行数量）
        List<OrderAfterSaleItem> items = snapshotItems(order, BigDecimal.ZERO, true);
        if (param.getExchangeSkuId() != null) {
            items.forEach(item -> {
                item.setExchangeSkuId(param.getExchangeSkuId());
                item.setExchangeQuantity(Optional.ofNullable(param.getExchangeQuantity())
                        .filter(q -> q > 0).orElse(item.getQuantity()));
            });
        }

        // 先拦重复申请，避免白建一张换货单再整笔回滚
        checkNoPendingAfterSale(order, OrderAfterSale.Type.EXCHANGE);
        // 再生成免支付换货单（订单写入），单号随建单落库，审核阶段不再重复生成
        String exchangeOrderNo = createExchangeOrder(order, items, operator);
        OrderAfterSaleService.AfterSaleDTO afterSale = createAfterSale(order, OrderAfterSale.Type.EXCHANGE,
                param.getReasonType(), reason, items, exchangeOrderNo,
                context.getAction().getDesc(), operator);

        recordApplyLog(order, fromStatus, fromStatus, afterSale, operator);
        log.info("订单发起换货申请: orderNo={}, afterSaleNo={}, exchangeOrderNo={}",
                order.getOrderNo(), afterSale.getAfterSaleNo(), exchangeOrderNo);

        Map<String, Object> data = new HashMap<>(afterSaleData(afterSale));
        data.put("exchangeOrderNo", exchangeOrderNo);
        return ProcessResult.success(order, data);
    }

    /** 调内部动作生成 0 元免支付换货单：所有新订单写入仍统一走 OrderService#process。 */
    private String createExchangeOrder(OrderService.OrderDTO order, List<OrderAfterSaleItem> items,
                                       WebOperator operator) {
        List<Map<String, Object>> exchangeItems = items.stream()
                .map(item -> Map.<String, Object>of(
                        "skuId", item.getExchangeSkuId(),
                        "quantity", item.getExchangeQuantity(),
                        "remark", "订单[" + order.getOrderNo() + "]换货"))
                .toList();
        ProcessResult result = orderService.process(OrderService.ProcessReq.builder()
                .action(Action.EXCHANGE_CREATE)
                .id(order.getId())
                .params(Map.of(
                        "items", exchangeItems,
                        "free", true,
                        "remark", "订单[" + order.getOrderNo() + "]换货，免支付"))
                .operator(operator)
                .build());
        Zssert.check(result.getOrder() != null, ResultCode.INVALID_PARAMS, "换货单生成失败");
        return result.getOrder().getOrderNo();
    }

    /** 换货参数：不传 exchangeSkuId 即同款同数量换货。 */
    @Data
    public static class Param {
        private OrderAfterSale.ReasonType reasonType;
        private String reason;
        /** 换货目标 SKU（异款换货）；为空表示同款换货 */
        private Long exchangeSkuId;
        /** 换货目标数量；为空沿用原订单行数量 */
        private Integer exchangeQuantity;
    }
}
