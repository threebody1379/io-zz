package io.zz.mdm.material.event.inner.handler;

import io.zz.mdm.material.event.inner.MdmEventCode;
import io.zz.mdm.material.event.inner.payload.BrandUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 品牌事件消费者：当前只记录日志，消费逻辑必须保持幂等。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BrandEventHandler {
    private final EventConsumer eventConsumer;

    public void onBrand(Event event, EventConsumer.Context context) {
        log.info("mdm brand upserted: {}", event.normalize(BrandUpsertedPayload.class));
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MdmEventCode.BRAND_UPSERTED, this::onBrand, "onBrand@BrandEventHandler");
    }
}
