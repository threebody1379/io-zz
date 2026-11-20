package io.zz.uc.org.service;

import io.zz.uc.org.entity.Tenant;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * org 域 Bean 转换器（组织已迁移至主数据，这里只保留租户映射）。
 */
@Mapper(componentModel = "spring", implementationName = "OrgBeanConverterImpl")
public interface OrgBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TenantService.TenantDTO fromTenant(Tenant tenant);
}
