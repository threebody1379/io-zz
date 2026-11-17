package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.TicketType;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TicketTypeBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketTypeService.TicketTypeDTO fromType(TicketType type);
}
