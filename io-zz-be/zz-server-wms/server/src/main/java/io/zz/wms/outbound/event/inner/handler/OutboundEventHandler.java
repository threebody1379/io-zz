package io.zz.wms.outbound.event.inner.handler;

import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.wms.core.event.inner.handler.CoreEventHandler;
import io.zz.wms.outbound.event.inner.OutboundEventCode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 出库域事件消费入口：统一委托 core 的变更日志写入器，
 * 出库单的字段级差异与状态推进按 Log.RefType.OUTBOUND_ORDER 记入 wms_log。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboundEventHandler {

    private final EventConsumer eventConsumer;
    private final CoreEventHandler coreEventHandler;

    public void onEvent(Event event, EventConsumer.Context context) {
        coreEventHandler.onEvent(event, context);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OutboundEventCode.OUTBOUND_ORDER_UPSERTED,
                this::onEvent, "onEvent@OutboundEventHandler");
        eventConsumer.registerHandler(OutboundEventCode.OUTBOUND_ORDER_STATUS_CHANGED,
                this::onEvent, "onEvent@OutboundEventHandler");
    }
}
