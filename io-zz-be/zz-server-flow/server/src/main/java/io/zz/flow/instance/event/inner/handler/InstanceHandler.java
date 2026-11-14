package io.zz.flow.instance.event.inner.handler;

import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.InstanceUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 流程实例变更事件的服务内消费者：只做可观测性日志，具体业务由其他订阅方各自处理。
 * <p>
 * 消费逻辑必须幂等（MQ 可能重复投递）；handler 别名固定 "onEvent@XxxHandler" 便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceHandler {

    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        InstanceUpsertedPayload payload = event.normalize(InstanceUpsertedPayload.class);
        log.debug("instance upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(FlowEventCode.INSTANCE_UPSERTED,
                this::onEvent, "onEvent@InstanceHandler");
    }
}
