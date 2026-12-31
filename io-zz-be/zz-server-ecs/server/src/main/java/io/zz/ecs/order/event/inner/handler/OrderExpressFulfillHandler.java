package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.order.fulfill.FulfillCallbackExecutor;
import io.zz.ecs.order.fulfill.FulfillProcessor;
import io.zz.ecs.order.fulfill.impl.ExpressFulfillProcessor;
import io.zz.ecs.tms.event.inner.TmsEventCode;
import io.zz.ecs.tms.event.inner.payload.ExpressOrderUpsertedPayload;
import io.zz.ecs.tms.service.ExpressOrderService;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 快递单消息 → 订单行履约：取快递单 {@code ext} 里的履约业务单号 {@code bizNo}（订单号，存量单可能没有），
 * 构造 EXPRESS 路径的回调上下文交给 {@link FulfillCallbackExecutor#process} 分发，
 * 由路径实现定位该批次明细、执行器统一推进履约状态与聚合刷新订单主状态。
 * <p>
 * 与 TMS 域的自动取号 handler 订阅同一事件码（消费者按事件码保存全部 handler），本 handler 用独立别名注册，
 * 不改写物流单本身，遵守「TMS 不反向改写订单」的边界。只处理关联了订单的物流单；
 * 重复投递由行状态 CAS 幂等跳过。handler 别名固定格式 "onEvent@OrderExpressFulfillHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderExpressFulfillHandler {
    private final EventConsumer eventConsumer;
    private final FulfillCallbackExecutor fulfillCallbackExecutor;

    public void onEvent(Event event, EventConsumer.Context context) {
        ExpressOrderUpsertedPayload payload = event.normalize(ExpressOrderUpsertedPayload.class);
        ExpressOrderService.ExpressOrderDTO newValue = payload == null ? null : payload.getNewValue();
        if (newValue == null || newValue.getOrderId() == null || newValue.getOrderId() <= 0
                || StringUtils.isBlank(newValue.getExpressOrderNo()) || newValue.getStatus() == null) {
            return;
        }
        try {
            fulfillCallbackExecutor.process(FulfillProcessor.FulfillCallbackContext.builder()
                    .path(FulfillProcessor.FulfillPath.EXPRESS)
                    .orderId(newValue.getOrderId())
                    .bizNo(ExpressFulfillProcessor.bizNoOf(newValue.getExt()))
                    .expressOrderNo(newValue.getExpressOrderNo())
                    .expressStatus(newValue.getStatus())
                    .build());
        } catch (Exception e) {
            log.error("快递单回写订单履约失败: expressOrderNo={}, status={}",
                    newValue.getExpressOrderNo(), newValue.getStatus(), e);
            throw e;
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(TmsEventCode.TMS_EXPRESS_ORDER_UPSERTED, this::onEvent,
                "onEvent@OrderExpressFulfillHandler");
    }
}
