package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.TicketGroup;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface GroupBeanConverter {

    /**
     * 必须禁用 builder 模式（GroupDTO 带 @SuperBuilder，MapStruct 1.6 默认走 builder 会漏字段）。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketGroupService.GroupDTO fromGroup(TicketGroup group);
}
