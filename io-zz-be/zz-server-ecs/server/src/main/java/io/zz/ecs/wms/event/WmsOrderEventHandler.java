package io.zz.ecs.wms.event;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderUpsertedPayload;
import io.zz.ecs.order.service.OrderService.OrderDTO;
import io.zz.ecs.wms.service.OrderStockService;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 订阅订单事件，将订单状态迁移映射为库存动作。
 * <p>
 * 消费逻辑幂等（MQ 可能重复投递）：InventoryService.process 已按 (仓库+SKU+业务类型+订单号) 去重，
 * 故重复事件不会重复占用/出库。handler 仅做状态迁移识别与异常兜底，失败不影响其它消费者。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsOrderEventHandler {

    private final EventConsumer eventConsumer;
    private final OrderStockService orderStockService;

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrderEventCode.ORDER_UPSERTED, this::onEvent, "onEvent@WmsOrderEventHandler");
    }

    public void onEvent(Event event, EventConsumer.Context context) {
        OrderUpsertedPayload payload = event.normalize(OrderUpsertedPayload.class);
        OrderDTO newValue = payload.getNewValue();
        OrderDTO oldValue = payload.getOldValue();
        if (newValue == null) {
            return;
        }
        Order.Status ns = newValue.getStatus();
        Order.Status os = oldValue == null ? null : oldValue.getStatus();
        try {
            if (ns == Order.Status.PAID && os != Order.Status.PAID) {
                orderStockService.handleOrderPaid(newValue);
            } else if (ns == Order.Status.SHIPPED && os != Order.Status.SHIPPED) {
                orderStockService.handleOrderShipped(newValue);
            } else if (ns == Order.Status.REFUNDED && os != Order.Status.REFUNDED) {
                // 退款：退货入库 or 释放占用 由 OrderStockService 按是否已有发货流水决定
                orderStockService.handleOrderRefunded(newValue);
            } else if ((ns == Order.Status.CANCELLED || ns == Order.Status.CLOSED)
                    && (os == Order.Status.PAID || os == Order.Status.FULFILLING)) {
                // 防御：异常流程在已支付态被取消/关闭时，释放占用（状态机正常不会走到，避免库存锁死）
                orderStockService.handleOrderReleased(newValue);
            }
        } catch (Exception e) {
            // 库存联动失败不应阻断订单事件链路；记录日志以便补偿
            log.error("订单库存联动失败 orderNo={}", newValue.getOrderNo(), e);
        }
    }
}
