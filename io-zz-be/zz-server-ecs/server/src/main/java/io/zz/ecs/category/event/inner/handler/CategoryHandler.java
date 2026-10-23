package io.zz.ecs.category.event.inner.handler;

import io.zz.ecs.category.event.inner.CategoryEventCode;
import io.zz.ecs.category.event.inner.payload.CategoryUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CategoryHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        CategoryUpsertedPayload payload = event.normalize(CategoryUpsertedPayload.class);
        log.info("category upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(CategoryEventCode.CATEGORY_UPSERTED, this::onEvent, "onEvent@CategoryHandler");
    }
}
