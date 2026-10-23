package io.zz.ecs.category.service;

import io.zz.ecs.category.entity.Category;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface CategoryBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CategoryService.CategoryDTO fromCategory(Category category);
}
