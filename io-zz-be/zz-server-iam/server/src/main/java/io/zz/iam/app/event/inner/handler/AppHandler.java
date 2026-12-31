package io.zz.iam.app.event.inner.handler;

import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.iam.app.event.inner.AppEventCode;
import io.zz.iam.app.event.inner.payload.AppUpsertedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AppHandler {
    private final EventConsumer eventConsumer;

    public void onAppEvent(Event event, EventConsumer.Context context) {
        AppUpsertedPayload payload = event.normalize(AppUpsertedPayload.class);
        log.info("app upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(AppEventCode.APP_UPSERTED, this::onAppEvent, "onAppEvent@AppHandler");
    }
}
