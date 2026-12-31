package io.zz.mdm.foundation.service;

import io.zz.mdm.foundation.entity.Attr;
import io.zz.mdm.foundation.entity.Category;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** foundation 域唯一 BeanConverter：分类 Entity → DTO 映射集中在此。 */
@Mapper(componentModel = "spring", implementationName = "CategoryBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CategoryService.CategoryDTO fromCategory(Category category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CategoryService.CategoryTreeNodeDTO categoryToTreeNode(Category category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AttrService.AttrDTO fromAttr(Attr attr);
}
