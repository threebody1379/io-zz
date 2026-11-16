package io.zz.ticket.ticket.event.inner.handler;

import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.ticket.ticket.event.inner.TicketGroupEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketGroupUpsertedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 班组变更事件处理器（消费逻辑必须幂等）。别名固定格式 "onEvent@TicketGroupHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TicketGroupHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        TicketGroupUpsertedPayload payload = event.normalize(TicketGroupUpsertedPayload.class);
        log.info("ticket group upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(TicketGroupEventCode.TICKET_GROUP_UPSERTED,
                this::onEvent, "onEvent@TicketGroupHandler");
    }
}
