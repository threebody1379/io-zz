package io.zz.ticket.ticket.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * SLA 内部事件码：配置变更与工单 SLA 等级变更。
 */
@Getter
@AllArgsConstructor
public enum TicketSlaEventCode implements IEventCode {
    TICKET_SLA_CONFIG_UPSERTED("ticket-sla-config-upserted", "SLA配置变更"),
    TICKET_SLA_LEVEL_CHANGED("ticket-sla-level-changed", "SLA等级变更"),
    ;

    private final String eventName;
    private final String desc;
}
