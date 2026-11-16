package io.zz.ticket.ticket.event.inner.handler;

import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.ticket.ticket.event.inner.TicketEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketUpsertedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@TicketHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TicketHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        TicketUpsertedPayload payload = event.normalize(TicketUpsertedPayload.class);
        log.info("ticket upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(TicketEventCode.TICKET_UPSERTED, this::onEvent, "onEvent@TicketHandler");
    }
}
