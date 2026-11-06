package io.zz.ecs.order.fulfill;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.service.OrderItemService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 订单履约执行器：履约发起链路的统一入口，订单变更事件 handler 直接调本类；
 * 回传链路由同包的 {@link FulfillCallbackExecutor} 承接，两者覆盖履约的完整闭环。
 * <p>
 * 执行流程：按 orderId 回查订单与待履约行 → 订单状态准入 → 按「履约路径 + 交付编码」分批
 * → 每批用订单号作为 {@code bizNo} 调 {@link FulfillProcessorRegistry} 分发
 * → 把逐行返回的履约单号 CAS 回填 {@code order_item.fulfill_no}。
 * <p>
 * 分批口径：同一路径、同一 {@code deliverCode}（同一权益规则 / 同一承运商）的多行合并为一批，
 * 例如两个实物商品共用一个包裹发货时只建一张快递单，两行回填同一个快递单号；
 * 不同承运商仍各建各的单，避免把不合单的明细硬塞进同一包裹。
 * <p>
 * 不接收事件里的明细快照：{@code ORDER_UPSERTED} 的 payload 是变更时刻的快照，
 * 事件可能来自建单、支付回写或履约状态推进，只有回查的行才能用来建外部单据。
 * 重复投递靠行上的 {@code fulfillNo}（JSON 数组，未回填时为 NULL）幂等跳过。
 * <p>
 * 本类是事务边界：各路径处理器与本类的单号回填在同一事务内完成，处理器不再另开事务。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FulfillExecutor {

    /** 允许发起 / 继续履约的订单状态：未支付、逆向流程、履约终态均不在内 */
    public static final Set<Order.Status> FULFILLABLE_ORDER_STATUSES = Set.of(
            Order.Status.PAID, Order.Status.FULFILLING, Order.Status.SHIPPED);

    private final OrderService orderService;
    private final OrderItemService orderItemService;
    private final FulfillProcessorRegistry fulfillProcessorRegistry;

    /** 为订单下所有「待履约且尚未绑定单据」的行按批次发起履约并回填单号 */
    @Transactional(rollbackFor = Throwable.class)
    public void execute(Long orderId) {
        Zssert.checkNonNull(orderId, "订单ID不能为空");
        OrderService.OrderDTO order = orderOf(orderId);
        if (order == null) {
            log.warn("自动履约跳过：订单不存在, orderId={}", orderId);
            return;
        }
        if (!FULFILLABLE_ORDER_STATUSES.contains(order.getStatus())) {
            log.info("自动履约跳过：订单[{}]当前状态[{}]不可履约", order.getOrderNo(), order.getStatus());
            return;
        }
        List<OrderItemService.OrderItemDTO> pending = orderItemService.list(OrderItemService.ListReq.builder()
                        .orderId(orderId)
                        .fulfillNoUnbound(true)
                        .limitSize(10000)
                        .build())
                .stream()
                .filter(e -> e.getFulfillStatus() == OrderItem.FulfillStatus.PENDING)
                .toList();
        // 幂等：全部行已发起履约（或本来就没有可自动履约的行）时直接结束
        if (pending.isEmpty()) {
            return;
        }
        String bizNo = order.getOrderNo();
        Map<FulfillGroup, List<OrderItemService.OrderItemDTO>> groups = pending.stream()
                .collect(Collectors.groupingBy(e -> new FulfillGroup(
                                FulfillProcessor.FulfillPath.of(e.getDeliveryType()),
                                StringUtils.defaultString(e.getDeliverCode())),
                        LinkedHashMap::new, Collectors.toList()));
        for (Map.Entry<FulfillGroup, List<OrderItemService.OrderItemDTO>> entry : groups.entrySet()) {
            fulfillGroup(bizNo, order, entry.getValue());
        }
    }

    /** 发起一个履约批次，并把逐行结果 CAS 回填到本批次的明细上 */
    private void fulfillGroup(String bizNo, OrderService.OrderDTO order,
                              List<OrderItemService.OrderItemDTO> group) {
        List<FulfillProcessor.FulfillResult> results = fulfillProcessorRegistry.fulfill(
                FulfillProcessor.FulfillContext.builder()
                        .bizNo(bizNo)
                        .order(order)
                        .items(new ArrayList<>(group))
                        .build());
        Map<Long, List<String>> byItemId = CollectionUtils.isEmpty(results) ? Map.of()
                : results.stream()
                .filter(e -> e.getOrderItemId() != null && !CollectionUtils.isEmpty(e.getFulfillNos()))
                .collect(Collectors.toMap(FulfillProcessor.FulfillResult::getOrderItemId,
                        FulfillProcessor.FulfillResult::getFulfillNos, (a, b) -> a));
        for (OrderItemService.OrderItemDTO item : group) {
            List<String> fulfillNo = byItemId.get(item.getId());
            if (CollectionUtils.isEmpty(fulfillNo)) {
                // 空履约（自提 / 核销）没有外部单据，当前链路不推进，待核销 / 自提消息接入
                continue;
            }
            OrderItemService.UpsertDTO res = orderItemService.upsert(OrderItemService.UpsertReq.builder()
                    .item(OrderItem.builder().id(item.getId()).fulfillNo(fulfillNo).build())
                    .expectFulfillStatuses(Set.of(OrderItem.FulfillStatus.PENDING))
                    .expectNullFields(List.of("fulfillNo"))
                    .scene("订单履约单号回填")
                    .operator(WebOperator.SYS)
                    .build());
            if (!res.isChanged()) {
                log.info("履约单号已被并发回填，跳过: itemId={}", item.getId());
                continue;
            }
            log.info("订单明细履约已发起: bizNo={}, itemId={}, deliveryType={}, fulfillNo={}",
                    bizNo, item.getId(), item.getDeliveryType(), fulfillNo);
        }
    }

    /** 履约批次分组键：同一路径 + 同一交付编码才能共用一次履约 */
    private record FulfillGroup(FulfillProcessor.FulfillPath path, String deliverCode) {
    }

    private OrderService.OrderDTO orderOf(Long orderId) {
        return orderService.list(OrderService.ListReq.builder()
                        .id(orderId)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
    }
}
