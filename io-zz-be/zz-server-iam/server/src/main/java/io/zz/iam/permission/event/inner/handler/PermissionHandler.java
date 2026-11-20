package io.zz.iam.permission.event.inner.handler;

import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.iam.permission.event.inner.PermissionEventCode;
import io.zz.iam.permission.event.inner.payload.ResourceUpsertedPayload;
import io.zz.iam.permission.event.inner.payload.RoleUpsertedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PermissionHandler {
    private final EventConsumer eventConsumer;

    public void onResourceEvent(Event event, EventConsumer.Context context) {
        ResourceUpsertedPayload payload = event.normalize(ResourceUpsertedPayload.class);
        log.info("resource upserted: {}", payload);
    }

    public void onRoleEvent(Event event, EventConsumer.Context context) {
        RoleUpsertedPayload payload = event.normalize(RoleUpsertedPayload.class);
        log.info("role upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(PermissionEventCode.RESOURCE_UPSERTED, this::onResourceEvent, "onResourceEvent@PermissionHandler");
        eventConsumer.registerHandler(PermissionEventCode.ROLE_UPSERTED, this::onRoleEvent, "onRoleEvent@PermissionHandler");
    }
}
