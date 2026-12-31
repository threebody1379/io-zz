package io.zz.member.category.service;

import io.zz.member.category.entity.MemberCategory;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** 会员分类域唯一 BeanConverter：Entity → DTO 映射集中在此。 */
@Mapper(componentModel = "spring", implementationName = "MemberCategoryBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberCategoryService.MemberCategoryDTO fromMemberCategory(MemberCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberCategoryService.MemberCategoryTreeNodeDTO memberCategoryToTreeNode(MemberCategory category);
}
