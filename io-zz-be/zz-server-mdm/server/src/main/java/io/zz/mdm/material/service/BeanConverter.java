package io.zz.mdm.material.service;

import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.MaterialAttr;
import io.zz.mdm.material.entity.MaterialCategory;
import io.zz.mdm.material.entity.Unit;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 物料域唯一 BeanConverter（铁律 #14）：所有 Entity → DTO 映射集中在此。
 * 注意：implementationName 必须唯一，否则与其它域的 BeanConverterImpl 冲突。
 */
@Mapper(componentModel = "spring", implementationName = "MaterialBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MaterialService.MaterialDTO fromMaterial(Material material);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MaterialCategoryService.MaterialCategoryDTO fromCategory(MaterialCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MaterialCategoryService.MaterialCategoryTreeNodeDTO categoryToTreeNode(MaterialCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    UnitService.UnitDTO fromUnit(Unit unit);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MaterialAttrService.MaterialAttrDTO fromAttr(MaterialAttr attr);


}
