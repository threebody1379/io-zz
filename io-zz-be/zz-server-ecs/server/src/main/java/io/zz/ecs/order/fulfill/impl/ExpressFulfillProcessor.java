package io.zz.ecs.order.fulfill.impl;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.fulfill.FulfillProcessor;
import io.zz.ecs.order.service.OrderItemService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.service.ExpressOrderService;
import io.zz.ecs.tms.service.LogisticsSupplierService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 快递履约路径：发起侧按批次合单，回调侧按快递状态映射目标履约状态并定位包裹覆盖的多行。
 * <p>
 * 发起：一批明细（同一 {@code deliverCode}，即同一承运商）共用一个包裹、只建一张快递单，
 * 批内每行都回填同一个 {@code tms_express_order.express_order_no}；
 * 快递单 {@code ext} 带上本次履约的 {@code bizNo}（订单号）与覆盖的明细业务单号列表便于追溯。
 * <p>
 * 回调：{@code IN_TRANSIT / DELIVERED → 履约中}、{@code SIGNED → 已履约}，
 * PENDING / EXCEPTION / CANCELLED 不推进（需人工处理）；按 {@code bizNo} 或订单ID捞行后
 * 用快递单号匹配 {@code fulfill_no}，一个包裹覆盖的多行一起返回，交由
 * {@code FulfillCallbackExecutor} 统一 CAS 更新与刷新订单。
 * <p>
 * 承运商取号与状态回写由 TMS 侧的 {@code ExpressOrderHandler} / 状态同步任务驱动。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpressFulfillProcessor implements FulfillProcessor {

    /** 快递单 ext 中承载本次履约业务单号的 key：一个包裹可能覆盖多行，故不放单个明细单号 */
    private static final String EXPRESS_BIZ_NO_KEY = "bizNo";

    /** 快递单 ext 中承载本批次覆盖的明细业务单号列表（追溯用） */
    private static final String EXPRESS_ORDER_ITEM_NOS_KEY = "orderItemNos";

    /** 从快递单 ext 读出本次履约的业务单号；存量 / 手工单没有该标记时返回 null */
    public static String bizNoOf(Map<String, Object> ext) {
        Object raw = ext == null ? null : ext.get(EXPRESS_BIZ_NO_KEY);
        return raw == null ? null : raw.toString();
    }

    private final ExpressOrderService expressOrderService;
    private final LogisticsSupplierService logisticsSupplierService;
    private final OrderItemService orderItemService;

    @Override
    public FulfillProcessor.FulfillPath path() {
        return FulfillProcessor.FulfillPath.EXPRESS;
    }

    @Override
    public List<FulfillResult> fulfill(FulfillContext context) {
        OrderService.OrderDTO order = context.getOrder();
        List<OrderItem> items = context.getItems();
        String bizNo = context.getBizNo();
        String deliverCode = context.deliverCode();
        LogisticsSupplier.Type type;
        try {
            // 存量 / 手工单可能没有交付编码：按启用且已装配的档案解析，而不是硬编码 SF
            type = StringUtils.isBlank(deliverCode)
                    ? logisticsSupplierService.defaultType()
                    : LogisticsSupplier.Type.valueOf(deliverCode);
        } catch (IllegalArgumentException e) {
            throw ResultCode.INVALID_PARAMS.toException("快递履约批次[{}]承运商类型[{}]不支持",
                    bizNo, deliverCode);
        }
        LogisticsSupplierService.LogisticsSupplierDTO supplier = logisticsSupplierService.list(
                        LogisticsSupplierService.ListReq.builder()
                                .type(type)
                                .status(EnableEnum.ENABLE)
                                .limitSize(1)
                                .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException(
                        "承运商类型[{}]未配置启用的物流供应商", type.name()));

        // 同一包裹件数 = 批次内全部明细数量之和
        int quantity = items.stream()
                .mapToInt(e -> Optional.ofNullable(e.getQuantity()).filter(n -> n > 0).orElse(1))
                .sum();
        ExpressOrder expressOrder = ExpressOrder.builder()
                .supplierId(supplier.getId())
                .orderId(order.getId())
                .orderNo(bizNo)
                .receiverName(Optional.ofNullable(order.getReceiverName()).orElse(""))
                .receiverPhone(Optional.ofNullable(order.getReceiverPhone()).orElse(""))
                .receiverAddress(receiverAddress(order))
                .quantity(quantity)
                .ext(Map.<String, Object>of(
                        EXPRESS_BIZ_NO_KEY, bizNo,
                        EXPRESS_ORDER_ITEM_NOS_KEY, context.orderItemNos()))
                .remark("订单履约自动建单，业务单号=" + bizNo + "，明细数=" + items.size())
                .build();
        String expressOrderNo = expressOrderService.upsert(ExpressOrderService.UpsertReq.builder()
                .expressOrder(expressOrder)
                .scene("订单履约自动建快递单")
                .operator(WebOperator.SYS)
                .build()).getExpressOrder().getExpressOrderNo();
        Zssert.checkStringNotEmpty(expressOrderNo, ResultCode.INVALID_PARAMS,
                "履约批次[{}]建快递单未返回单号", bizNo);
        // 同一包裹：批内每个明细回填同一个快递单号
        return items.stream()
                .map(e -> FulfillResult.builder()
                        .orderItemId(e.getId())
                        .fulfillNos(List.of(expressOrderNo))
                        .build())
                .toList();
    }

    /** 快递状态回调：按物流状态映射目标状态，并把包裹覆盖的多行一起返回待推进 */
    @Override
    public List<FulfillCallbackResult> callback(FulfillCallbackContext context) {
        String expressOrderNo = context.getExpressOrderNo();
        ExpressOrder.Status status = context.getExpressStatus();
        if (StringUtils.isBlank(expressOrderNo) || status == null) {
            return List.of();
        }
        OrderItem.FulfillStatus target = switch (status) {
            // 已取号发货 / 已送达：行处于履约中
            case IN_TRANSIT, DELIVERED -> OrderItem.FulfillStatus.FULFILLING;
            // 已签收：行履约完成
            case SIGNED -> OrderItem.FulfillStatus.COMPLETED;
            // PENDING 未发货、EXCEPTION / CANCELLED 需人工处理，均不推进
            default -> null;
        };
        if (target == null) {
            return List.of();
        }
        List<OrderItemService.OrderItemDTO> items = resolveItems(context, expressOrderNo);
        if (items.isEmpty()) {
            log.info("快递单未关联订单明细，跳过: orderId={}, expressOrderNo={}",
                    context.getOrderId(), expressOrderNo);
            return List.of();
        }
        String remark = "快递单状态[" + status.getDesc() + "]：" + expressOrderNo;
        return items.stream()
                .map(e -> FulfillCallbackResult.builder()
                        .item(e)
                        .targetStatus(target)
                        .messageNo(expressOrderNo)
                        .remark(remark)
                        .build())
                .toList();
    }

    /**
     * 定位包裹覆盖的履约行：优先按 {@code bizNo}（订单号）捞行，存量 / 手工单退回按 orderId；
     * 再按快递单号匹配 {@code fulfill_no}，防止串单。
     */
    private List<OrderItemService.OrderItemDTO> resolveItems(
            FulfillCallbackContext context, String expressOrderNo) {
        List<OrderItemService.OrderItemDTO> candidates;
        if (StringUtils.isNotBlank(context.getBizNo())) {
            candidates = orderItemService.list(OrderItemService.ListReq.builder()
                    .orderNo(context.getBizNo())
                    .limitSize(10000)
                    .build());
        } else {
            candidates = orderItemService.list(OrderItemService.ListReq.builder()
                    .orderId(context.getOrderId())
                    .limitSize(10000)
                    .build());
        }
        // JSON 数组无法用等值条件查，按订单捞出行后在内存匹配单号
        return candidates.stream()
                .filter(e -> OrderItem.containsFulfillNo(e.getFulfillNo(), expressOrderNo))
                .toList();
    }

    private static String receiverAddress(Order order) {
        return Stream.of(order.getReceiverProvince(), order.getReceiverCity(),
                        order.getReceiverDistrict(), order.getReceiverTown(), order.getReceiverDetail())
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.joining(" "));
    }
}
