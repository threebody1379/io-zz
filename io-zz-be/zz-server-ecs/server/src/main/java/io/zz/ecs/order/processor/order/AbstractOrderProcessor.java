package io.zz.ecs.order.processor.order;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 订单动作处理器基类：统一订单加载、可支付校验与操作日志留痕口径。
 * <p>
 * 子类只写自己的动作逻辑；这里<b>不写订单</b>——下单 / 状态流转一律走 {@code OrderService#upsert}，
 * 日志一律走 {@link OrderLogService}，保证操作人、时间与摘要口径一致。
 */
@Slf4j
public abstract class AbstractOrderProcessor implements OrderProcessor {

    protected final OrderService orderService;
    protected final OrderLogService orderLogService;

    protected AbstractOrderProcessor(OrderService orderService, OrderLogService orderLogService) {
        this.orderService = orderService;
        this.orderLogService = orderLogService;
    }

    /**
     * 按 ID 或订单号加载订单（含明细，不存在直接抛业务异常）。
     * <p>
     * id 优先：两个条件同时传时若都拼进查询会取交集，反而查不到。
     */
    protected OrderService.OrderDTO requireOrder(Long id, String orderNo) {
        Zssert.isTrue(id != null || StringUtils.isNotBlank(orderNo), "订单ID与订单号不能同时为空");
        return orderService.list(OrderService.ListReq.builder()
                        .id(id)
                        .orderNo(id == null ? orderNo : null)
                        .needItems(true)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("订单不存在"));
    }

    /**
     * 待付金额 = 应付金额 - 已收金额：支持定金 + 尾款的分次支付。
     */
    protected BigDecimal waitPayAmount(OrderService.OrderDTO order) {
        return Optional.ofNullable(order.getPayAmount()).orElse(BigDecimal.ZERO)
                .subtract(Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO));
    }

    /**
     * 校验订单可支付：非终态、未付清、待付金额大于 0。
     */
    protected void checkPayable(OrderService.OrderDTO order) {
        Order.Status status = order.getStatus();
        Zssert.check(!Optional.ofNullable(status).map(Order.Status::isFinal).orElse(false),
                ResultCode.INVALID_PARAMS, "订单[{}]已终态，不能支付", order.getOrderNo());
        Zssert.check(!Optional.ofNullable(status).map(Order.Status::isPaid).orElse(false),
                ResultCode.INVALID_PARAMS, "订单[{}]已支付，无需重复支付", order.getOrderNo());
        Zssert.check(waitPayAmount(order).signum() > 0, ResultCode.INVALID_PARAMS,
                "订单[{}]待付金额为 0，无需支付", order.getOrderNo());
    }

    /**
     * 写订单操作日志（append-only，归属 {@code refType=ORDER} + {@code refId=订单ID}）。
     * <p>
     * 非状态类操作（改价、备注等）{@code fromStatus} / {@code toStatus} 传 null；
     * 日志时间取动作发生时间，缺省由日志服务补当前时间。
     */
    protected void recordLog(OrderService.OrderDTO order, OrderLog.Action action,
                             Order.Status fromStatus, Order.Status toStatus, String content,
                             WebOperator operator) {
        orderLogService.record(OrderLogService.RecordReq.builder()
                .refType(OrderLog.RefType.ORDER)
                .refId(order.getId())
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .action(action)
                .fromStatus(fromStatus)
                .toStatus(toStatus)
                .content(content)
                .operator(operator)
                .build());
    }
}
