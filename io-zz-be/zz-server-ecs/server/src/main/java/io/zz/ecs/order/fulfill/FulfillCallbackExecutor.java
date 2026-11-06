package io.zz.ecs.order.fulfill;

import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.service.OrderItemService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;

/**
 * 履约回调执行器：接收事件 handler 构造好的回调上下文，
 * 经 {@link FulfillProcessorRegistry} 按 {@link FulfillProcessor.FulfillPath} 分发给对应实现的
 * {@link FulfillProcessor#callback} 解析，再统一 CAS 推进明细状态；
 * 只有本行状态确实更新成功时才聚合刷新 {@code order.status}。
 * <p>
 * 事件特有的逻辑（过滤与上下文构造、来源单号解析、份数到账判定、物流状态映射、定位明细）
 * 分别在事件 handler 与各路径实现里，本执行器只保留各路径共用的
 * 幂等 / 归属 / 订单准入 / CAS / 刷新口径，与发起侧 {@link FulfillExecutor} 对称构成履约闭环。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>事件 handler 负责过滤事件并构造 {@link FulfillProcessor.FulfillCallbackContext}、
 *         指定履约路径后调本类的 {@code process}，不判断状态、不写库；</li>
 *     <li>行状态一律走 {@link OrderItemService#upsert} 的 CAS 条件更新，
 *         重复投递 / 乱序消息 / 并发竞争都在 DB 级跳过，不抛业务异常阻塞 MQ；</li>
 *     <li>只有 CAS 命中（{@code UpsertDTO.changed=true}）才调
 *         {@link OrderService#refreshFulfillStatus} 聚合刷新订单主状态，避免无谓刷新与重复事件。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FulfillCallbackExecutor {

    private final OrderService orderService;
    private final OrderItemService orderItemService;
    private final FulfillProcessorRegistry fulfillProcessorRegistry;

    /**
     * 按回调上下文指定的路径分发给对应实现的 {@code callback}，并统一推进返回的待更新行。
     * <p>
     * 事务边界在这里：路径实现解析事件、定位明细，与本类的 CAS 更新、刷新订单在同一事务内完成。
     */
    @Transactional(rollbackFor = Throwable.class)
    public void process(FulfillProcessor.FulfillCallbackContext context) {
        apply(fulfillProcessorRegistry.process(context));
    }

    /** 统一推进各路径 {@code callback} 返回的待更新行；只有 CAS 更新成功才刷新订单主状态 */
    private void apply(List<FulfillProcessor.FulfillCallbackResult> results) {
        if (CollectionUtils.isEmpty(results)) {
            return;
        }
        for (FulfillProcessor.FulfillCallbackResult result : results) {
            if (result.getItem() == null || result.getTargetStatus() == null) {
                continue;
            }
            advance(result.getItem(), result.getTargetStatus(), result.getMessageNo(), result.getRemark());
        }
    }

    /**
     * 外部单据消息回写：幂等 / 归属 / 订单准入校验 → 明细状态 CAS → 更新成功才聚合刷新订单主状态。
     * <p>
     * 重复投递、乱序消息、并发竞争都在这里或 DB 级 CAS 处跳过，不抛业务异常阻塞 MQ。
     */
    private void advance(OrderItemService.OrderItemDTO item, OrderItem.FulfillStatus target,
                         String messageNo, String remark) {
        OrderItem.FulfillStatus current = item.getFulfillStatus();
        if (current == null || current.isFinal() || !target.getPrev().contains(current)) {
            log.info("履约回写幂等跳过: itemId={}, {} -> {}", item.getId(), current, target);
            return;
        }
        // 只接受已发起履约且单号在 JSON 数组内的行：管理端手工建的单、其它订单的单据消息不能串写
        if (CollectionUtils.isEmpty(item.getFulfillNo())
                || (StringUtils.isNotBlank(messageNo)
                && !OrderItem.containsFulfillNo(item.getFulfillNo(), messageNo))) {
            log.warn("履约回写跳过：履约单号不匹配, itemId={}, fulfillNo={}, messageNo={}",
                    item.getId(), item.getFulfillNo(), messageNo);
            return;
        }
        OrderService.OrderDTO order = orderService.list(OrderService.ListReq.builder()
                        .id(item.getOrderId()).limitSize(1).build())
                .stream().findFirst().orElse(null);
        if (order == null || !FulfillExecutor.FULFILLABLE_ORDER_STATUSES.contains(order.getStatus())) {
            log.info("履约回写跳过：订单[{}]当前状态[{}]不可履约", item.getOrderId(),
                    order == null ? null : order.getStatus());
            return;
        }
        OrderItemService.UpsertDTO res = orderItemService.upsert(OrderItemService.UpsertReq.builder()
                .item(OrderItem.builder().id(item.getId()).fulfillStatus(target).build())
                .expectFulfillStatuses(target.getPrev())
                .scene(remark)
                .operator(WebOperator.SYS)
                .build());
        if (!res.isChanged()) {
            log.info("履约回写并发跳过: itemId={}, target={}", item.getId(), target);
            return;
        }
        // 行状态确实更新了才尝试聚合刷新订单主状态；刷新口径统一由入口维护
        orderService.refreshFulfillStatus(OrderService.RefreshFulfillStatusReq.builder()
                .orderId(order.getId())
                .operator(WebOperator.SYS)
                .scene(remark)
                .build());
    }
}
