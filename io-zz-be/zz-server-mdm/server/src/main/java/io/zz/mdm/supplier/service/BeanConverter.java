package io.zz.mdm.supplier.service;

import io.zz.mdm.supplier.domain.Supplier;
import io.zz.mdm.supplier.domain.SupplierCategory;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 供应商域唯一 BeanConverter：所有 Entity → DTO 映射集中在此。
 * 注意：implementationName 必须唯一，否则与其它域的 BeanConverterImpl 冲突。
 */
@Mapper(componentModel = "spring", implementationName = "SupplierBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SupplierService.SupplierDTO fromSupplier(Supplier supplier);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SupplierCategoryService.SupplierCategoryDTO fromCategory(SupplierCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SupplierCategoryService.SupplierCategoryTreeNodeDTO categoryToTreeNode(SupplierCategory category);
}
