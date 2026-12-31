package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketCategory;
import io.zz.ticket.ticket.entity.TicketCommunication;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.entity.TicketSlaConfig;
import io.zz.ticket.ticket.entity.TicketType;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 工单域 Entity → DTO 转换器（整个 service 包共用一份）。
 * <p>
 * 必须禁用 builder 模式：DTO 带 {@code @SuperBuilder}，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
 * 而 phone 等字段 getter 按 JavaBeans 规则推断属性名，与 builder 方法大小写不匹配，导致字段被静默跳过、转换后为 null。
 * 改用无参构造 + setter 后可正常映射。
 */
@Mapper(componentModel = "spring")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketService.TicketDTO fromTicket(Ticket ticket);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketCategoryService.TicketCategoryDTO fromCategory(TicketCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketCategoryService.TicketCategoryTreeNodeDTO categoryToTreeNode(TicketCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketSlaService.TicketSlaDTO fromSla(TicketSla sla);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketSlaConfigService.TicketSlaConfigDTO fromConfig(TicketSlaConfig config);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketTypeService.TicketTypeDTO fromType(TicketType type);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketCommunicationService.TicketCommunicationDTO fromCommunication(TicketCommunication communication);
}
