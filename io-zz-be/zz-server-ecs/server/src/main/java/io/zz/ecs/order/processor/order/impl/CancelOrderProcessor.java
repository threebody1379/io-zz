package io.zz.ecs.order.processor.order.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.processor.order.AbstractOrderProcessor;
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
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
 * 统一走售后单：取消即生成一条 {@link OrderAfterSale.Type#CANCEL} 的售后单，作为这笔逆向交易的权威台账。
 * 未付款取消直接 APPLYING → APPROVED → COMPLETED（无退款）；
 * 已付定金取消推进到 REFUNDING 并逐笔向支付中心发起退款，退款成功后由售后单回写实际退款金额并完成
 * （见 {@code OrderAfterSaleHandler}）。
 * <p>
 * 订单终态仍由本动作即时置 {@link Order.Status#CANCELLED}（保证取消接口的即时契约）：退款只是资金动作，
 * 不改变订单终态（不进入 REFUNDING / REFUNDED），订单侧退款事实由售后单承载。
 * <p>
 * 取消必须先把该订单未支付的支付单关掉：否则渠道侧仍可继续支付一张已取消的订单。
 * 支付单关单失败（并发进入支付中 / 已支付）时整体回滚，让调用方刷新后重试。
 */
@Slf4j
@Component
public class CancelOrderProcessor extends AbstractOrderProcessor {

    private static final String DEFAULT_REASON = "用户取消";

    private final PayOrderService payOrderService;
    private final PayOrderQueryService payOrderQueryService;
    private final OrderAfterSaleService afterSaleService;
    private final OrderPaymentMapper orderPaymentMapper;

    public CancelOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                                PayOrderService payOrderService, PayOrderQueryService payOrderQueryService,
                                OrderAfterSaleService afterSaleService, OrderPaymentMapper orderPaymentMapper) {
        super(orderService, orderLogService);
        this.payOrderService = payOrderService;
        this.payOrderQueryService = payOrderQueryService;
        this.afterSaleService = afterSaleService;
        this.orderPaymentMapper = orderPaymentMapper;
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

        // 统一走售后单：取消即生成 Type.CANCEL 售后单，由其承载退款与逆向台账
        boolean paid = fromStatus.hasPaid();
        Long afterSaleId = createCancelAfterSale(order, reason, paid, context.getOperator());

        if (paid) {
            // 已有收款（定金）：售后单推进到退款中，并逐笔向支付中心发起退款
            advance(afterSaleId, OrderAfterSale.Status.APPROVED, "取消订单自动审核", context.getOperator());
            advance(afterSaleId, OrderAfterSale.Status.REFUNDING, "取消订单退款中", context.getOperator());
            refundPaid(order, reason, context.getOperator());
        } else {
            // 未付款：直接审核通过并完成（无退款）
            advance(afterSaleId, OrderAfterSale.Status.APPROVED, "取消订单自动审核", context.getOperator());
            advance(afterSaleId, OrderAfterSale.Status.COMPLETED, "取消订单完成", context.getOperator());
        }

        // 订单即时置为已取消（退款不改变终态；订单侧退款事实由售后单承载）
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

        recordLog(cancelled, OrderLog.Action.CANCEL, fromStatus, Order.Status.CANCELLED, reason,
                context.getOperator());
        return ProcessResult.success(cancelled);
    }

    /**
     * 生成取消订单售后单：明细为订单行快照；已付款时按已收金额在行间按实付比例分摊退款金额，
     * 末行补差以保证明细合计等于已收金额（主表退款金额由明细汇总）。
     */
    private Long createCancelAfterSale(OrderService.OrderDTO order, String reason, boolean paid, WebOperator operator) {
        List<OrderItem> orderItems = Optional.ofNullable(order.getItems()).orElse(List.of());
        Zssert.check(!orderItems.isEmpty(), ResultCode.INVALID_PARAMS,
                "订单[{}]无明细，不能生成售后单", order.getOrderNo());

        BigDecimal paidAmount = paid ? Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO)
                : BigDecimal.ZERO;
        BigDecimal totalItemPay = orderItems.stream()
                .map(e -> Optional.ofNullable(e.getPayAmount()).orElse(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<OrderAfterSaleItem> saleItems = new ArrayList<>(orderItems.size());
        BigDecimal allocated = BigDecimal.ZERO;
        for (int idx = 0; idx < orderItems.size(); idx++) {
            OrderItem it = orderItems.get(idx);
            BigDecimal lineRefund;
            if (!paid) {
                lineRefund = BigDecimal.ZERO;
            } else if (idx == orderItems.size() - 1) {
                lineRefund = paidAmount.subtract(allocated); // 末行补差，保证合计等于已收金额
            } else {
                lineRefund = totalItemPay.signum() > 0
                        ? Optional.ofNullable(it.getPayAmount()).orElse(BigDecimal.ZERO)
                        .multiply(paidAmount).divide(totalItemPay, 2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO;
            }
            allocated = allocated.add(lineRefund);
            saleItems.add(OrderAfterSaleItem.builder()
                    .orderItemId(it.getId())
                    .skuId(it.getSkuId())
                    .spuId(it.getSpuId())
                    .productName(it.getProductName())
                    .skuCode(it.getSkuCode())
                    .image(it.getImage())
                    .spec(it.getSpec())
                    .price(it.getPrice())
                    .quantity(it.getQuantity())
                    .refundAmount(lineRefund)
                    .build());
        }

        OrderAfterSale afterSale = OrderAfterSale.builder()
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .memberId(order.getMemberId())
                .merchantId(order.getMerchantId())
                .storeId(order.getStoreId())
                .type(OrderAfterSale.Type.CANCEL)
                .reason(reason)
                .payNo(paid ? firstPaidNo(order.getId()) : null)
                .build();

        OrderAfterSaleService.UpsertDTO created = afterSaleService.upsert(OrderAfterSaleService.UpsertReq.builder()
                .afterSale(afterSale)
                .items(saleItems)
                .scene("取消订单生成售后单")
                .operator(operator)
                .build());
        return created.getAfterSale().getId();
    }

    /**
     * 推进售后单状态：仅传 id + 目标状态，其余字段由 upsert 按库中旧值保持（状态机 CAS 校验在 upsert 内）。
     */
    private void advance(Long afterSaleId, OrderAfterSale.Status toStatus, String scene, WebOperator operator) {
        afterSaleService.upsert(OrderAfterSaleService.UpsertReq.builder()
                .afterSale(OrderAfterSale.builder().id(afterSaleId).status(toStatus).build())
                .scene(scene)
                .operator(operator)
                .build());
    }

    private String firstPaidNo(Long orderId) {
        OrderPayment payment = orderPaymentMapper.selectOne(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, orderId)
                .eq(OrderPayment::getStatus, OrderPayment.Status.SUCCESS)
                .orderByAsc(OrderPayment::getId)
                .last("limit 1"));
        return payment == null ? null : payment.getPayNo();
    }

    /**
     * 已收款项退款：按成功收款记录逐笔向支付中心发起退款（已付定金取消场景，订单终态仍为 CANCELLED）。
     */
    private void refundPaid(OrderService.OrderDTO order, String reason, WebOperator operator) {
        List<OrderPayment> payments = orderPaymentMapper.selectList(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, order.getId())
                .eq(OrderPayment::getStatus, OrderPayment.Status.SUCCESS)
                .orderByAsc(OrderPayment::getId));
        BigDecimal remaining = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO);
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
                    .params(Map.of("refundAmount", alloc, "bizNo", order.getOrderNo(), "reason", reason))
                    .operator(operator)
                    .build());
            remaining = remaining.subtract(alloc);
        }
        if (remaining.signum() > 0) {
            log.warn("订单[{}]取消退款未完全发起，剩余 {}", order.getOrderNo(), remaining);
        }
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
     * 取消参数：订单由入口按 id / orderNo 预加载，这里只需要取消原因。
     */
    @Data
    public static class Param {
        /** 取消原因（为空时记为「用户取消」） */
        private String reason;
    }
}
