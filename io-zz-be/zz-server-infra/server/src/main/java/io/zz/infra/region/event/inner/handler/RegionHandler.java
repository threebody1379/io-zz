package io.zz.infra.region.event.inner.handler;

import io.zz.infra.region.event.inner.RegionEventCode;
import io.zz.infra.region.event.inner.payload.RegionUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RegionHandler {
    private final EventConsumer eventConsumer;

    public void onRegionEvent(Event event, EventConsumer.Context context) {
        RegionUpsertedPayload payload = event.normalize(RegionUpsertedPayload.class);
        log.info("region upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(RegionEventCode.REGION_UPSERTED, this::onRegionEvent, "onRegionEvent@RegionHandler");
    }
}
