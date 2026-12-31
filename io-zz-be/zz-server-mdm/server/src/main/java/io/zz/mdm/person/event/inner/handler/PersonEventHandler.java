package io.zz.mdm.person.event.inner.handler;

import io.zz.mdm.person.event.inner.PersonEventCode;
import io.zz.mdm.person.event.inner.payload.PersonUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 人员域事件消费者：当前只记录日志，消费逻辑必须保持幂等（MQ 可能重复投递）。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersonEventHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        log.info("mdm person upserted: {}", event.normalize(PersonUpsertedPayload.class));
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(PersonEventCode.PERSON_UPSERTED, this::onEvent, "onEvent@PersonEventHandler");
    }
}
