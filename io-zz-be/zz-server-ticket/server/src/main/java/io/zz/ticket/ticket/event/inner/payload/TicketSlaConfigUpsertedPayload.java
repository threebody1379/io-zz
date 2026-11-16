package io.zz.ticket.ticket.event.inner.payload;

import io.zz.ticket.ticket.service.TicketSlaConfigService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketSlaConfigUpsertedPayload implements Serializable {
    private TicketSlaConfigService.TicketSlaConfigDTO newValue;
    private TicketSlaConfigService.TicketSlaConfigDTO oldValue;
}
