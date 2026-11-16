package io.zz.ticket.ticket.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 班组域服务内事件码。事件名小写中划线，常量名大写下划线 + 语义后缀。
 */
@Getter
@AllArgsConstructor
public enum TicketGroupEventCode implements IEventCode {

    TICKET_GROUP_UPSERTED("ticket-group-upserted", "班组变更"),
    ;

    private final String eventName;
    private final String desc;
}
