package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.TicketCategory;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 工单分类 Entity → DTO 转换器。
 * <p>
 * 必须禁用 builder 模式：DTO 带 {@code @SuperBuilder}，MapStruct 1.6 默认走 builder 会静默跳过字段。
 */
@Mapper(componentModel = "spring", implementationName = "TicketCategoryBeanConverterImpl")
public interface TicketCategoryBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketCategoryService.TicketCategoryDTO fromCategory(TicketCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TicketCategoryService.TicketCategoryTreeNodeDTO categoryToTreeNode(TicketCategory category);
}
