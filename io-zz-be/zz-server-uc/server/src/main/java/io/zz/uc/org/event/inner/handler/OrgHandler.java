package io.zz.uc.org.event.inner.handler;

import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.uc.org.event.inner.OrgEventCode;
import io.zz.uc.org.event.inner.payload.OrgUpsertedPayload;
import io.zz.uc.org.event.inner.payload.PostUpsertedPayload;
import io.zz.uc.org.event.inner.payload.TenantUpsertedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrgHandler {
    private final EventConsumer eventConsumer;

    public void onOrgEvent(Event event, EventConsumer.Context context) {
        OrgUpsertedPayload payload = event.normalize(OrgUpsertedPayload.class);
        log.info("org upserted: {}", payload);
    }

    public void onPostEvent(Event event, EventConsumer.Context context) {
        PostUpsertedPayload payload = event.normalize(PostUpsertedPayload.class);
        log.info("post upserted: {}", payload);
    }

    public void onTenantEvent(Event event, EventConsumer.Context context) {
        TenantUpsertedPayload payload = event.normalize(TenantUpsertedPayload.class);
        log.info("tenant upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrgEventCode.ORG_UPSERTED, this::onOrgEvent, "onOrgEvent@OrgHandler");
        eventConsumer.registerHandler(OrgEventCode.POST_UPSERTED, this::onPostEvent, "onPostEvent@OrgHandler");
        eventConsumer.registerHandler(OrgEventCode.TENANT_UPSERTED, this::onTenantEvent, "onTenantEvent@OrgHandler");
    }
}
