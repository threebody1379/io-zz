package io.zz.mdm.org.event.inner.handler;

import io.zz.mdm.org.event.inner.OrgEventCode;
import io.zz.mdm.org.event.inner.payload.OrgUpsertedPayload;
import io.zz.mdm.org.event.inner.payload.PostUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 组织域事件消费者：当前只记录日志，消费逻辑必须保持幂等（MQ 可能重复投递）。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrgEventHandler {
    private final EventConsumer eventConsumer;

    public void onOrg(Event event, EventConsumer.Context context) {
        log.info("mdm org upserted: {}", event.normalize(OrgUpsertedPayload.class));
    }

    public void onPost(Event event, EventConsumer.Context context) {
        log.info("mdm post upserted: {}", event.normalize(PostUpsertedPayload.class));
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrgEventCode.ORG_UPSERTED, this::onOrg, "onOrg@OrgEventHandler");
        eventConsumer.registerHandler(OrgEventCode.POST_UPSERTED, this::onPost, "onPost@OrgEventHandler");
    }
}
