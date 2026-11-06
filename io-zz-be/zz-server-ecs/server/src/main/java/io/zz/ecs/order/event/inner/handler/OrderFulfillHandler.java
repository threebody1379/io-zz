package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderUpsertedPayload;
import io.zz.ecs.order.fulfill.FulfillExecutor;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 订单变更 → 自动履约：与日志 handler 共同订阅 {@code ORDER_UPSERTED}
 * （消费者按事件码保存全部 handler，各 handler 用独立别名注册）。
 * <p>
 * 用 payload 的 newValue / oldValue 判断「订单是否处于可履约阶段」；明细一律不用事件里的快照，
 * 由 {@link FulfillExecutor#execute(Long)} 按 orderId 重新查库取最新行，再按行的
 * {@code deliveryType} 分发到履约路径（快递 / 权益 / 空履约）。
 * <p>
 * 幂等：executor 只处理「待履约且 fulfillNo 未回填」的行，重复投递与履约回写再次触发的事件都只是空跑。
 * 消费失败向上抛出由 MQ 重试；handler 别名固定格式 "onEvent@OrderFulfillHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderFulfillHandler {
    private final EventConsumer eventConsumer;
    private final FulfillExecutor fulfillExecutor;

    public void onEvent(Event event, EventConsumer.Context context) {
        OrderUpsertedPayload payload = event.normalize(OrderUpsertedPayload.class);
        OrderService.OrderDTO newValue = payload == null ? null : payload.getNewValue();
        if (newValue == null || newValue.getId() == null) {
            return;
        }
        // 未支付 / 逆向 / 履约终态都不发起履约；款项齐备后到完成前的每次变更都检查一遍，
        // 这样「支付成功」「已支付订单追加明细」等场景都能覆盖到新增的待履约行。
        if (!FulfillExecutor.FULFILLABLE_ORDER_STATUSES.contains(newValue.getStatus())) {
            return;
        }
        OrderService.OrderDTO oldValue = payload.getOldValue();
        log.info("订单变更检查履约: orderId={}, orderNo={}, {} -> {}",
                newValue.getId(), newValue.getOrderNo(),
                oldValue == null ? null : oldValue.getStatus(), newValue.getStatus());
        try {
            // 事件里的 items 可能是变更前 / 并发时刻的快照，必须重新获取明细再按路径履约
            fulfillExecutor.execute(newValue.getId());
        } catch (Exception e) {
            log.error("订单自动履约失败: orderId={}, orderNo={}", newValue.getId(), newValue.getOrderNo(), e);
            throw e;
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrderEventCode.ORDER_UPSERTED, this::onEvent,
                "onEvent@OrderFulfillHandler");
    }
}
