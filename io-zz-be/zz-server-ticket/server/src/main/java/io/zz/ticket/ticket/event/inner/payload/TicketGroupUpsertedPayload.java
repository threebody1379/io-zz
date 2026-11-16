package io.zz.ticket.ticket.event.inner.payload;

import io.zz.ticket.ticket.service.TicketGroupService;
import lombok.*;

import java.io.Serializable;

/**
 * 班组变更事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketGroupUpsertedPayload implements Serializable {
    private TicketGroupService.GroupDTO newValue;
    private TicketGroupService.GroupDTO oldValue;
}
