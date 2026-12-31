package io.zz.wms.quality.event.inner.handler;

import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.wms.core.event.inner.handler.CoreEventHandler;
import io.zz.wms.quality.event.inner.QualityEventCode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 质检域事件消费入口：统一委托 core 的变更日志写入器，
 * 任务字段级差异按 Log.RefType.QUALITY_TASK 记入 wms_log。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QualityEventHandler {

    private final EventConsumer eventConsumer;
    private final CoreEventHandler coreEventHandler;

    public void onEvent(Event event, EventConsumer.Context context) {
        coreEventHandler.onEvent(event, context);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(QualityEventCode.QUALITY_TASK_UPSERTED,
                this::onEvent, "onEvent@QualityEventHandler");
    }
}
