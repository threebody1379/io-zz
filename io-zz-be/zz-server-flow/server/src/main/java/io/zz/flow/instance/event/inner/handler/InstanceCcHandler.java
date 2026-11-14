package io.zz.flow.instance.event.inner.handler;

import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.InstanceCcUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 抄送变更事件的服务内消费者：只做可观测性日志，具体业务由其他订阅方各自处理。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceCcHandler {

    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        InstanceCcUpsertedPayload payload = event.normalize(InstanceCcUpsertedPayload.class);
        log.debug("instance cc upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(FlowEventCode.INSTANCE_CC_UPSERTED,
                this::onEvent, "onEvent@InstanceCcHandler");
    }
}
