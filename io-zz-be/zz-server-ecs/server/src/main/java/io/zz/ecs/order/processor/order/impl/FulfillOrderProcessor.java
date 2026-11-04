package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.order.AbstractOrderProcessor;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 明细履约：按明细批量推进履约状态，支持同一订单内各行处于不同履约阶段
 * （虚拟商品先履约、实物后发货，或分批发货 / 拆单履约）。
 * <p>
 * 本动作是行履约状态的<b>唯一写入口</b>：状态机 CAS 与订单主状态聚合都在 {@link OrderService#fulfill} 内，
 * 这里只负责参数校验、留痕；{@code upsert} 会忽略请求里传入的 fulfillStatus，防止旁路改状态。
 * <p>
 * 请求示例：{@code {"action":"FULFILL","id":1,"itemIds":[3],"status":"COMPLETED"}}。
 */
@Slf4j
@Component
public class FulfillOrderProcessor extends AbstractOrderProcessor {

    public FulfillOrderProcessor(OrderService orderService, OrderLogService orderLogService) {
        super(orderService, orderLogService);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderService.OrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);

        Zssert.checkNotEmpty(param.getItemIds(), "履约明细不能为空");
        Zssert.checkNonNull(param.getStatus(), "目标履约状态不能为空");
        Zssert.check(param.getStatus() != OrderItem.FulfillStatus.PENDING,
                ResultCode.INVALID_PARAMS, "不能把明细回退为待履约");

        Order.Status fromStatus = order.getStatus();
        OrderService.OrderDTO updated = orderService.fulfill(OrderService.FulfillReq.builder()
                .orderId(order.getId())
                .itemIds(param.getItemIds())
                .target(param.getStatus())
                .remark(param.getRemark())
                .operator(context.getOperator())
                .build());
        Order.Status toStatus = updated.getStatus();

        // 日志动作按本次行的履约方式判定：虚拟发放 / 到店核销走 VERIFY，实体交付走 CONFIRM
        boolean allVirtualOrVerify = Optional.ofNullable(order.getItems()).orElse(List.of()).stream()
                .filter(e -> param.getItemIds().contains(e.getId()))
                .allMatch(e -> e.getDeliveryType() == Sku.DeliveryType.VIRTUAL
                        || e.getDeliveryType() == Sku.DeliveryType.VERIFY);
        OrderLog.Action logAction;
        if (param.getStatus() == OrderItem.FulfillStatus.FULFILLING) {
            logAction = OrderLog.Action.SHIP;
        } else if (toStatus == Order.Status.COMPLETED) {
            logAction = OrderLog.Action.COMPLETE;
        } else {
            logAction = allVirtualOrVerify ? OrderLog.Action.VERIFY : OrderLog.Action.CONFIRM;
        }

        String itemIds = param.getItemIds().stream().map(String::valueOf)
                .collect(Collectors.joining(","));
        String content = "明细履约至[" + param.getStatus().getDesc() + "]，行ID: " + itemIds
                + Optional.ofNullable(param.getRemark()).filter(e -> !e.isBlank())
                        .map(e -> "，备注: " + e).orElse("");
        // 部分履约时订单主状态可能不变，此时不写状态流转（from/toStatus 传 null）
        boolean statusChanged = fromStatus != toStatus;
        recordLog(updated, logAction,
                statusChanged ? fromStatus : null,
                statusChanged ? toStatus : null,
                content, context.getOperator());
        return ProcessResult.success(updated);
    }

    /**
     * 履约参数：订单由入口按 id / orderNo 预加载，这里只声明本次履约的行与目标状态。
     */
    @Data
    public static class Param {
        /** 本次履约的明细ID（同一订单内可分批提交） */
        private Set<Long> itemIds;
        /** 目标状态：FULFILLING 发货/发放中，COMPLETED 确认收货/核销/虚拟到账 */
        private OrderItem.FulfillStatus status;
        /** 备注 */
        private String remark;
    }
}
