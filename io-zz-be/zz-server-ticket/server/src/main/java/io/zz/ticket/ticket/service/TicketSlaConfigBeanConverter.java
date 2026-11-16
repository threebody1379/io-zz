package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.TicketSlaConfig;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TicketSlaConfigBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketSlaConfigService.TicketSlaConfigDTO fromConfig(TicketSlaConfig config);
}
