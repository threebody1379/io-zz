package io.zz.ticket.ticket.event.inner.payload;

import io.zz.ticket.ticket.entity.TicketSla;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * SLA 等级由定时扫描判定变化后发出，消费方按 newLevel 决定通知与升级对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketSlaLevelChangedPayload implements Serializable {
    private Long ticketId;
    private String ticketCode;
    private TicketSla.Level oldLevel;
    private TicketSla.Level newLevel;
    /** 触发本次变更的截止时间（响应或解决） */
    private LocalDateTime deadline;
    private Long assigneeId;
    private String assigneeName;
    private Long handleWorkGroupId;
}
