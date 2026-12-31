package io.zz.ticket.ticket.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum TicketEventCode implements IEventCode {
    TICKET_UPSERTED("ticket-upserted", "工单变更"),
    TICKET_STATUS_CHANGED("ticket-status-changed", "工单状态变更"),
    ;

    private final String eventName;
    private final String desc;
}
