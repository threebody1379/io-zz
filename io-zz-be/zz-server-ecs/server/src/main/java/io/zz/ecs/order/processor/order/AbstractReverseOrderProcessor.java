package io.zz.ecs.order.processor.order;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 逆向订单动作基类：取消 / 仅退款 / 退货退款 / 换货共用。
 * <p>
 * 职责边界（按订单动作层与售后动作层划分）：
 * <ul>
 *     <li><b>本层只做两件事</b>：创建对应类型的售后单（初始状态 {@code APPLYING}）+ 修改订单本身
 *         （状态 / 换货单 / 订单操作日志）；</li>
 *     <li>售后单的审核、拒绝、要求寄回、确认收货、<b>实际退款</b>、换货发货、撤销，
 *         全部由 {@code OrderAfterSaleProcessor} 的动作处理器推进，订单动作不再代劳；</li>
 *     <li>因此本层不调用支付中心退款、不调用售后动作层的 APPROVE / REFUND。</li>
 * </ul>
 * 建单口径统一在这里：订单行快照、退款金额按行实付比例分摊（末行补差）、同类型在途售后单去重、
 * 原支付单号回填；售后单号 / 状态 / 明细汇总仍由 {@code OrderAfterSaleService#upsert} 生成。
 */
@Slf4j
public abstract class AbstractReverseOrderProcessor extends AbstractOrderProcessor {

    protected final OrderAfterSaleService afterSaleService;
    private final OrderPaymentMapper orderPaymentMapper;

    protected AbstractReverseOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                                            OrderAfterSaleService afterSaleService,
                                            OrderPaymentMapper orderPaymentMapper) {
        super(orderService, orderLogService);
        this.afterSaleService = afterSaleService;
        this.orderPaymentMapper = orderPaymentMapper;
    }

    /**
     * 逆向动作的订单状态写入：统一走 {@code OrderService#upsert}，保留状态机 CAS 与终态白名单。
     */
    protected OrderService.OrderDTO updateOrderStatus(OrderService.OrderDTO order, Order.Status toStatus,
                                                      String scene, WebOperator operator) {
        return orderService.upsert(OrderService.UpsertReq.builder()
                .order(Order.builder()
                        .id(order.getId())
                        .status(toStatus)
                        .build())
                .scene(scene)
                .operator(operator)
                .build()).getOrder();
    }

    /**
     * 退款类动作准入：状态在可退款集合内，且实收大于已退。
     * 订单已在 REFUNDING 时允许分次申请，额度由 {@code checkRefundable} 的在途占用兜底。
     */
    protected BigDecimal requireRefundable(OrderService.OrderDTO order) {
        Order.Status status = order.getStatus();
        Zssert.check(status != null && Order.Status.refundAllowedFrom().contains(status),
                ResultCode.INVALID_PARAMS, "订单[{}]当前状态[{}]不能发起退款类售后，请先取消",
                order.getOrderNo(), status == null ? "空" : status.getDesc());
        BigDecimal paid = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO);
        BigDecimal refunded = Optional.ofNullable(order.getRefundAmount()).orElse(BigDecimal.ZERO);
        BigDecimal refundable = paid.subtract(refunded);
        Zssert.check(refundable.signum() > 0, ResultCode.INVALID_PARAMS,
                "订单[{}]无可退金额（已收 %s，已退 %s）", order.getOrderNo(), paid, refunded);
        return refundable;
    }

    /** 是否存在成功收款记录：售后动作层的实际退款按收款记录逐笔发起，无记录时建单没有意义。 */
    protected boolean hasSuccessfulPayment(Long orderId) {
        return orderPaymentMapper.selectCount(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, orderId)
                .eq(OrderPayment::getStatus, OrderPayment.Status.SUCCESS)) > 0;
    }

    /**
     * 按订单行生成售后明细快照，退款金额按行实付比例分摊、末行补差保证合计精确等于申请金额。
     * 换货类型不产生退款金额，并以「同款同数量」回填换货目标（调用方可按请求覆盖）。
     */
    protected List<OrderAfterSaleItem> snapshotItems(OrderService.OrderDTO order, BigDecimal refundAmount,
                                                     boolean exchange) {
        List<OrderItem> orderItems = Optional.ofNullable(order.getItems()).orElse(List.of());
        Zssert.check(!orderItems.isEmpty(), ResultCode.INVALID_PARAMS,
                "订单[{}]无明细，不能生成售后单", order.getOrderNo());
        BigDecimal totalLinePay = orderItems.stream()
                .map(e -> Optional.ofNullable(e.getPayAmount()).orElse(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal requested = exchange ? BigDecimal.ZERO
                : Optional.ofNullable(refundAmount).orElse(BigDecimal.ZERO);
        List<OrderAfterSaleItem> items = new ArrayList<>(orderItems.size());
        BigDecimal allocated = BigDecimal.ZERO;
        for (int idx = 0; idx < orderItems.size(); idx++) {
            OrderItem it = orderItems.get(idx);
            BigDecimal lineRefund;
            if (idx == orderItems.size() - 1) {
                lineRefund = requested.subtract(allocated);
            } else {
                lineRefund = totalLinePay.signum() > 0
                        ? Optional.ofNullable(it.getPayAmount()).orElse(BigDecimal.ZERO)
                        .multiply(requested).divide(totalLinePay, 2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO;
            }
            allocated = allocated.add(lineRefund);
            items.add(OrderAfterSaleItem.builder()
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
                    .exchangeSkuId(exchange ? it.getSkuId() : null)
                    .exchangeQuantity(exchange ? it.getQuantity() : null)
                    .build());
        }
        return items;
    }

    /**
     * 创建逆向售后单（{@code APPLYING}）：只建单，不推进状态、不发起退款。
     * 后续审核与实际退款由 {@code /order/after-sale/process} 的动作完成。
     *
     * @param exchangeOrderNo 换货动作预生成的免支付换货单号，其它类型传 null
     */
    protected OrderAfterSaleService.AfterSaleDTO createAfterSale(OrderService.OrderDTO order,
                                                                OrderAfterSale.Type type,
                                                                OrderAfterSale.ReasonType reasonType,
                                                                String reason,
                                                                List<OrderAfterSaleItem> items,
                                                                String exchangeOrderNo,
                                                                String scene,
                                                                WebOperator operator) {
        checkNoPendingAfterSale(order, type);
        OrderAfterSale afterSale = OrderAfterSale.builder()
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .memberId(order.getMemberId())
                .merchantId(order.getMerchantId())
                .storeId(order.getStoreId())
                .type(type)
                .reasonType(Objects.requireNonNullElse(reasonType, OrderAfterSale.ReasonType.OTHER))
                .reason(reason)
                .payNo(firstPaidNo(order.getId()))
                .exchangeOrderNo(exchangeOrderNo)
                .build();
        return afterSaleService.upsert(OrderAfterSaleService.UpsertReq.builder()
                .afterSale(afterSale)
                .items(items)
                .scene(scene)
                .operator(operator)
                .build()).getAfterSale();
    }

    /** 同一订单同类型只允许一张在途售后单，避免重复申请占用可退额度 / 重复建换货单。 */
    protected void checkNoPendingAfterSale(OrderService.OrderDTO order, OrderAfterSale.Type type) {
        boolean pending = afterSaleService.list(OrderAfterSaleService.ListReq.builder()
                        .orderId(order.getId())
                        .type(type)
                        .limitSize(100)
                        .build())
                .stream()
                .anyMatch(e -> e.getStatus() != null && !e.getStatus().isFinal());
        Zssert.check(!pending, ResultCode.INVALID_PARAMS,
                "订单[{}]已有处理中的[{}]售后单，请先审核或撤销后再发起", order.getOrderNo(), type.name());
    }

    private String firstPaidNo(Long orderId) {
        OrderPayment payment = orderPaymentMapper.selectOne(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, orderId)
                .eq(OrderPayment::getStatus, OrderPayment.Status.SUCCESS)
                .orderByAsc(OrderPayment::getId)
                .last("limit 1"));
        return payment == null ? null : payment.getPayNo();
    }

    /** 逆向申请写订单日志（状态类动作带前后状态，换货等状态不变时前后相同）。 */
    protected void recordApplyLog(OrderService.OrderDTO order, Order.Status fromStatus, Order.Status toStatus,
                                  OrderAfterSaleService.AfterSaleDTO afterSale, WebOperator operator) {
        recordLog(order, OrderLog.Action.AFTER_SALE_APPLY, fromStatus, toStatus,
                "申请售后[" + afterSale.getAfterSaleNo() + "]，类型 " + afterSale.getType()
                        + "，待审核；审核与实际退款由售后单动作推进", operator);
    }

    /** 逆向动作统一返回：带上新建的售后单号 / ID，便于管理端跳转到售后单继续处理。 */
    protected Map<String, Object> afterSaleData(OrderAfterSaleService.AfterSaleDTO afterSale) {
        return Map.of("afterSaleId", afterSale.getId(), "afterSaleNo", afterSale.getAfterSaleNo(),
                "afterSaleStatus", afterSale.getStatus());
    }
}
