package io.zz.ticket.ticket.event.inner.payload;

import io.zz.ticket.ticket.entity.Ticket;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 事件体：工单状态变更。必须 implements Serializable，四件套注解缺一不可。
 * 仅当工单主档真实写库且状态发生变化时由 TicketService 发布。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketStatusChangedPayload implements Serializable {
    /** 工单ID */
    private Long ticketId;
    /** 工单编号 */
    private String ticketCode;
    /** 变更前状态 */
    private Ticket.Status oldStatus;
    /** 变更后状态 */
    private Ticket.Status newStatus;
}
