package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.order.AbstractReverseOrderProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderLogService;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 取消订单（订单动作）：创建 {@link OrderAfterSale.Type#CANCEL} 售后单 + 把订单即时置 {@code CANCELLED}。
 * <p>
 * 与「关闭」的区别：取消是主动行为，落 {@code cancel_time} / {@code cancel_reason}；
 * 关闭是超时未支付的系统收尾，落 {@code close_time}（不在本动作内）。
 * <p>
 * 职责边界：本动作只建单与改订单，<b>不再自动审核、也不自动发起退款</b>。
 * 未付款取消在售后单页 APPROVE 后自动完成；已付定金取消由 APPROVE → REFUND 逐笔出款，
 * 退款成功后由 {@code OrderAfterSaleHandler} 回写实际退款并完成售后单。
 * <p>
 * 取消必须先把该订单未支付的支付单关掉：否则渠道侧仍可继续支付一张已取消的订单。
 * 支付单关单失败（并发进入支付中 / 已支付）时整体回滚，让调用方刷新后重试。
 */
@Slf4j
@Component
public class CancelOrderProcessor extends AbstractReverseOrderProcessor {

    private static final String DEFAULT_REASON = "用户取消";

    private final PayOrderService payOrderService;
    private final PayOrderQueryService payOrderQueryService;

    public CancelOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                                OrderAfterSaleService afterSaleService, OrderPaymentMapper orderPaymentMapper,
                                PayOrderService payOrderService, PayOrderQueryService payOrderQueryService) {
        super(orderService, orderLogService, afterSaleService, orderPaymentMapper);
        this.payOrderService = payOrderService;
        this.payOrderQueryService = payOrderQueryService;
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
        Zssert.checkNonNull(fromStatus, ResultCode.INVALID_PARAMS, "订单[{}]状态为空，不能取消", order.getOrderNo());
        Zssert.check(!fromStatus.isFinal(), ResultCode.INVALID_PARAMS,
                "订单[{}]已终态[{}]，不能取消", order.getOrderNo(), fromStatus.getDesc());
        Zssert.check(fromStatus.isWaitPay(), ResultCode.INVALID_PARAMS,
                "订单[{}]当前状态[{}]不能直接取消，请走退货 / 仅退款售后", order.getOrderNo(), fromStatus.getDesc());

        // 先关支付单：关不掉说明并发进入了支付中 / 已支付，整体回滚让调用方刷新重试
        closeUnpaidPays(order.getOrderNo(), operator);

        // 建取消售后单（APPLYING）：已收定金按行实付分摊退款金额，未付款则为 0
        BigDecimal paidAmount = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO);
        List<OrderAfterSaleItem> items = snapshotItems(order, paidAmount, false);
        OrderAfterSaleService.AfterSaleDTO afterSale = createAfterSale(order, OrderAfterSale.Type.CANCEL,
                param.getReasonType(), reason, items, null, context.getAction().getDesc(), operator);

        // 订单即时终态：退款只是资金动作，不改变取消终态；订单侧退款事实由售后单承载
        LocalDateTime now = LocalDateTime.now();
        OrderService.OrderDTO cancelled = orderService.upsert(OrderService.UpsertReq.builder()
                .order(Order.builder()
                        .id(order.getId())
                        .status(Order.Status.CANCELLED)
                        .cancelTime(now)
                        .cancelReason(reason)
                        .build())
                .scene(context.getAction().getDesc())
                .operator(operator)
                .build()).getOrder();

        recordLog(cancelled, OrderLog.Action.CANCEL, fromStatus, Order.Status.CANCELLED,
                reason + "，已生成售后单[" + afterSale.getAfterSaleNo() + "]待审核", operator);
        log.info("订单取消: orderNo={}, afterSaleNo={}, paid={}",
                order.getOrderNo(), afterSale.getAfterSaleNo(), paidAmount);
        return ProcessResult.success(cancelled, afterSaleData(afterSale));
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

    /** 取消参数：订单由入口按 id / orderNo 预加载，这里只需要原因。 */
    @Data
    public static class Param {
        private String reason;
        private OrderAfterSale.ReasonType reasonType;
    }
}
