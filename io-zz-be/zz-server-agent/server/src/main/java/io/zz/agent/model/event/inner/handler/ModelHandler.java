package io.zz.agent.model.event.inner.handler;

import io.zz.agent.model.event.inner.ModelEventCode;
import io.zz.agent.model.event.inner.payload.ModelUpsertedPayload;
import io.zz.agent.model.event.inner.payload.ModelCredentialUpsertedPayload;
import io.zz.agent.model.event.inner.payload.ModelVendorUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@XxxHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModelHandler {
    private final EventConsumer eventConsumer;

    public void onModelCredentialUpserted(Event event, EventConsumer.Context context) {
        ModelCredentialUpsertedPayload payload = event.normalize(ModelCredentialUpsertedPayload.class);
        log.info("model credential upserted: {}", payload);
    }

    public void onModelUpserted(Event event, EventConsumer.Context context) {
        ModelUpsertedPayload payload = event.normalize(ModelUpsertedPayload.class);
        log.info("model upserted: {}", payload);
    }

    public void onModelVendorUpserted(Event event, EventConsumer.Context context) {
        ModelVendorUpsertedPayload payload = event.normalize(ModelVendorUpsertedPayload.class);
        log.info("model vendor upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(ModelEventCode.MODEL_CREDENTIAL_UPSERTED, this::onModelCredentialUpserted, "onEvent@ModelHandler");
        eventConsumer.registerHandler(ModelEventCode.MODEL_UPSERTED, this::onModelUpserted,
                "onEvent@ModelHandler");
        eventConsumer.registerHandler(ModelEventCode.MODEL_VENDOR_UPSERTED, this::onModelVendorUpserted,
                "onEvent@ModelHandler");
    }
}
