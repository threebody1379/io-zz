package io.zz.ecs.member.account.event.inner.handler;

import io.zz.ecs.member.account.event.inner.MemberAccountEventCode;
import io.zz.ecs.member.account.event.inner.payload.MemberAccountUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@MemberAccountHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberAccountHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        MemberAccountUpsertedPayload payload = event.normalize(MemberAccountUpsertedPayload.class);
        log.info("member account upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MemberAccountEventCode.MEMBER_ACCOUNT_UPSERTED, this::onEvent, "onEvent@MemberAccountHandler");
    }
}
