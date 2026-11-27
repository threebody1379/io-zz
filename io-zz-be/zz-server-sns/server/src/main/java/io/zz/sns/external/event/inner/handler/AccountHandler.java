package io.zz.sns.external.event.inner.handler;

import io.zz.sns.external.event.inner.AccountEventCode;
import io.zz.sns.external.event.inner.payload.AccountUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 账号变更事件消费（幂等，仅记录账号标识，不打印凭证）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        AccountUpsertedPayload payload = event.normalize(AccountUpsertedPayload.class);
        Long accountId = payload.getNewValue() == null ? null : payload.getNewValue().getId();
        log.info("sns account upserted: id={}", accountId);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(AccountEventCode.ACCOUNT_UPSERTED, this::onEvent, "onEvent@AccountHandler");
    }
}
