package io.zz.infra.mcs.event.inner.handler;

import io.zz.infra.mcs.event.inner.McsRuleEventCode;
import io.zz.infra.mcs.event.inner.payload.McsRuleUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@XxxHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class McsRuleHandler {
    private final EventConsumer eventConsumer;

    public void onUpserted(Event event, EventConsumer.Context context) {
        McsRuleUpsertedPayload payload = event.normalize(McsRuleUpsertedPayload.class);
        log.info("mcs rule upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(McsRuleEventCode.MCS_RULE_UPSERTED, this::onUpserted, "onUpserted@McsRuleHandler");
    }
}
