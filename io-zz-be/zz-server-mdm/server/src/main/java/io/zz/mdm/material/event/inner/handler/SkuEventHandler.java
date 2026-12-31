package io.zz.mdm.material.event.inner.handler;

import io.zz.mdm.material.event.inner.MdmEventCode;
import io.zz.mdm.material.event.inner.payload.SkuUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** SKU 事件消费者：当前只记录日志，消费逻辑必须保持幂等（MQ 可能重复投递）。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SkuEventHandler {
    private final EventConsumer eventConsumer;

    public void onSku(Event event, EventConsumer.Context context) {
        log.info("mdm sku upserted: {}", event.normalize(SkuUpsertedPayload.class));
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MdmEventCode.SKU_UPSERTED, this::onSku, "onSku@SkuEventHandler");
    }
}
