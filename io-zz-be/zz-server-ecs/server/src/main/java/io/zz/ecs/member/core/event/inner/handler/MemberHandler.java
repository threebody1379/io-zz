package io.zz.ecs.member.core.event.inner.handler;

import io.zz.ecs.member.core.event.inner.MemberEventCode;
import io.zz.ecs.member.core.event.inner.payload.MemberUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@MemberHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        MemberUpsertedPayload payload = event.normalize(MemberUpsertedPayload.class);
        log.info("member upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MemberEventCode.MEMBER_UPSERTED, this::onEvent, "onEvent@MemberHandler");
    }
}
