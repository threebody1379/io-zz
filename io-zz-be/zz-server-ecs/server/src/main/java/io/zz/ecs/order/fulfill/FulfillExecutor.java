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
 * 回传链路由同包的 {@link FulfillCallbackExecutor} 承接，覆盖快递单据的后续状态回写。
 * <p>
 * 执行流程：按 orderId 回查订单与待履约行 → 订单状态准入 → 按「履约路径 + 交付编码」分批
 * → 每批用订单号作为 {@code bizNo} 调 {@link FulfillProcessorRegistry} 分发
 * → 把逐行返回的履约单号 CAS 回填 {@code order_item.fulfill_no}。
 * <p>
 * 权益凭证类交付（虚拟权益 / 自提 / 到店核销）在发放完成的同一事务内即把行状态 CAS 推进到
 * {@link OrderItem.FulfillStatus#COMPLETED}，再统一聚合刷新订单主状态：交付物是权益凭证，
 * 到店核销属于权益自身生命周期，不回写订单；这样行完成不依赖 MQ 消息，事件丢失也不会卡单。
 * 快递行只回填运单号，状态继续由物流消息回写。
 * <p>
 * 分批口径：同一路径、同一 {@code deliverCode}（同一权益规则 / 同一承运商）的多行合并为一批，
 * 例如两个实物商品共用一个包裹发货时只建一张快递单，两行回填同一个快递单号；
 * 不同承运商仍各建各的单，避免把不合单的明细硬塞进同一包裹。
 * <p>
 * 不接收事件里的明细快照：{@code ORDER_UPSERTED} 的 payload 是变更时刻的快照，
 * 事件可能来自建单、支付回写或履约状态推进，只有回查的行才能用来建外部单据。
 * 重复投递靠行上的 {@code fulfillNo}（JSON 数组，未回填时为 NULL）幂等跳过。
 * <p>
 * 本类是事务边界：各路径处理器、单号回填、行状态推进与订单主状态刷新都在同一事务内完成，
 * 处理器不再另开事务。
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
        Map<Long, FulfillProcessor.FulfillResult> byItemId = CollectionUtils.isEmpty(results) ? Map.of()
                : results.stream()
                .filter(e -> e.getOrderItemId() != null && !CollectionUtils.isEmpty(e.getFulfillNos()))
                .collect(Collectors.toMap(FulfillProcessor.FulfillResult::getOrderItemId,
                        e -> e, (a, b) -> a));
        boolean advanced = false;
        for (OrderItemService.OrderItemDTO item : group) {
            FulfillProcessor.FulfillResult result = byItemId.get(item.getId());
            if (result == null) {
                continue;
            }
            OrderItem.FulfillStatus target = result.getTargetStatus();
            OrderItemService.UpsertDTO res = orderItemService.upsert(OrderItemService.UpsertReq.builder()
                    .item(OrderItem.builder()
                            .id(item.getId())
                            .fulfillNo(result.getFulfillNos())
                            .fulfillStatus(target)
                            .build())
                    // 发放即完成的路径允许 PENDING / FULFILLING 起跳；快递路径仍只允许 PENDING 回填单号
                    .expectFulfillStatuses(target == null
                            ? Set.of(OrderItem.FulfillStatus.PENDING) : target.getPrev())
                    .expectNullFields(List.of("fulfillNo"))
                    .scene(target == null ? "订单履约单号回填" : "权益发放完成")
                    .operator(WebOperator.SYS)
                    .build());
            if (!res.isChanged()) {
                log.info("履约单号已被并发回填，跳过: itemId={}", item.getId());
                continue;
            }
            if (target != null) {
                advanced = true;
            }
            log.info("订单明细履约已发起: bizNo={}, itemId={}, deliveryType={}, fulfillNo={}, target={}",
                    bizNo, item.getId(), item.getDeliveryType(), result.getFulfillNos(), target);
        }
        // 本批次确有行推进到已完成，统一按所有行聚合一次订单主状态（写 finish_time 由 refresh 负责）
        if (advanced) {
            orderService.refreshFulfillStatus(OrderService.RefreshFulfillStatusReq.builder()
                    .orderId(order.getId())
                    .scene("权益发放完成")
                    .operator(WebOperator.SYS)
                    .build());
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
