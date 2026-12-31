package io.zz.mdm.material.event.inner.handler;

import io.zz.mdm.material.event.inner.MdmEventCode;
import io.zz.mdm.material.event.inner.payload.MaterialUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 物料变更事件消费者：当前只记录日志，消费逻辑必须保持幂等（MQ 可能重复投递）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MdmEventHandler {
    private final EventConsumer eventConsumer;

    public void onMaterial(Event event, EventConsumer.Context context) {
        log.info("material upserted: {}", event.normalize(MaterialUpsertedPayload.class));
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MdmEventCode.MATERIAL_UPSERTED, this::onMaterial, "onMaterial@MdmEventHandler");
    }
}
