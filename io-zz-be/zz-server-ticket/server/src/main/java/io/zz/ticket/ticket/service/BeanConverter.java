package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.Ticket;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * TicketDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而 phone 等字段 getter 按 JavaBeans 规则推断属性名，与 builder 方法大小写不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketService.TicketDTO fromTicket(Ticket ticket);
}
