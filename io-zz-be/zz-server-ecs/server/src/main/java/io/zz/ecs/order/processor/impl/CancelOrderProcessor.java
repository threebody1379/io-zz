package io.zz.ecs.order.processor.impl;

import io.zz.ecs.order.dao.OrderLogMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.AbstractOrderProcessor;
import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 取消订单：未付齐的订单（PENDING / PARTIAL_PAID）由用户或后台主动取消。
 * <p>
 * 与「关闭」的区别：取消是主动行为，落 {@code cancel_time} / {@code cancel_reason}；
 * 关闭是超时未支付的系统收尾，落 {@code close_time}（不在本动作内）。
 * <p>
 * 取消必须先把该订单未支付的支付单关掉：否则渠道侧仍可继续支付一张已取消的订单。
 * 支付单关单失败（并发进入支付中 / 已支付）时整体回滚，让调用方刷新后重试。
 * <p>
 * 已收款项（PARTIAL_PAID 的定金）不会自动退回：取消只推进订单状态，退款走退款动作。
 */
@Slf4j
@Component
public class CancelOrderProcessor extends AbstractOrderProcessor {

    private static final String DEFAULT_REASON = "用户取消";

    private final PayOrderService payOrderService;
    private final PayOrderQueryService payOrderQueryService;
    private final OrderLogMapper orderLogMapper;

    public CancelOrderProcessor(OrderService orderService, PayOrderService payOrderService,
                                PayOrderQueryService payOrderQueryService, OrderLogMapper orderLogMapper) {
        super(orderService);
        this.payOrderService = payOrderService;
        this.payOrderQueryService = payOrderQueryService;
        this.orderLogMapper = orderLogMapper;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderService.OrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);
        String reason = Optional.ofNullable(param.getReason())
                .filter(StringUtils::isNotBlank).orElse(DEFAULT_REASON);

        Order.Status fromStatus = order.getStatus();
        Zssert.checkNonNull(fromStatus, ResultCode.INVALID_PARAMS, "订单[{}]状态为空，不能取消", order.getOrderNo());
        // 终态（已完成 / 已取消 / 已关闭 / 已退款）不再接受取消
        Zssert.check(!fromStatus.isFinal(), ResultCode.INVALID_PARAMS,
                "订单[{}]已终态[{}]，不能取消", order.getOrderNo(), fromStatus.getDesc());
        // 已付款 / 履约中的订单要退款，不能直接取消（金额口径与订单状态不能分叉）
        Zssert.check(fromStatus.isWaitPay(), ResultCode.INVALID_PARAMS,
                "订单[{}]当前状态[{}]不能直接取消，请走退款流程", order.getOrderNo(), fromStatus.getDesc());

        // 先关支付单：关不掉说明并发进入了支付中 / 已支付，整体回滚让调用方刷新重试
        closeUnpaidPays(order.getOrderNo(), context.getOperator());

        LocalDateTime now = LocalDateTime.now();
        OrderService.OrderDTO cancelled = orderService.upsert(OrderService.UpsertReq.builder()
                .order(Order.builder()
                        .id(order.getId())
                        .status(Order.Status.CANCELLED)
                        .cancelTime(now)
                        .cancelReason(reason)
                        .build())
                .scene(context.getAction().getDesc())
                .operator(context.getOperator())
                .build()).getOrder();

        recordLog(cancelled, fromStatus, reason, now, context.getOperator());

        // 已收款项（定金）不会随取消自动退回，交退款动作处理
        if (fromStatus.hasPaid()) {
            log.warn("订单[{}]取消时已收款[{}]，需发起退款", order.getOrderNo(), order.getPaidAmount());
        }
        return ProcessResult.success(cancelled);
    }

    /**
     * 关闭该订单下未支付的支付单（INIT / PAYING）。
     * <p>
     * USER_PAYING 不在这里处理：渠道可能已扣款，必须先查单确认或撤销，由支付中心自己的关单规则兜底。
     */
    private void closeUnpaidPays(String orderNo, WebOperator operator) {
        List<PayOrderQueryService.PayOrderDTO> pays = payOrderQueryService.list(
                PayOrderQueryService.ListReq.builder()
                        .bizType(OrderPayService.BIZ_TYPE_ORDER)
                        .bizNo(orderNo)
                        .statuses(Set.of(PayOrder.Status.INIT, PayOrder.Status.PAYING))
                        .limitSize(20)
                        .build());
        for (PayOrderQueryService.PayOrderDTO pay : pays) {
            payOrderService.process(PayOrderService.ProcessReq.builder()
                    .action(PayOrderProcessor.Action.CLOSE)
                    .id(pay.getId())
                    .params(Map.of("remark", "订单取消"))
                    .operator(operator)
                    .build());
            log.info("订单取消关闭支付单: orderNo={}, payNo={}", orderNo, pay.getPayNo());
        }
    }

    /**
     * 订单日志：append-only，记录取消这一状态流转。
     */
    private void recordLog(OrderService.OrderDTO order, Order.Status fromStatus, String reason,
                           LocalDateTime cancelTime, WebOperator operator) {
        orderLogMapper.insert(OrderLog.builder()
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .action(OrderLog.Action.CANCEL)
                .fromStatus(fromStatus)
                .toStatus(Order.Status.CANCELLED)
                .content(reason)
                .logTime(cancelTime)
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .modifier(operator.getOperatorName())
                .modifierId(operator.getOperatorId())
                .build());
    }

    /**
     * 取消参数：订单由入口按 id / orderNo 预加载，这里只需要取消原因。
     */
    @Data
    public static class Param {
        /** 取消原因（为空时记为「用户取消」） */
        private String reason;
    }
}
