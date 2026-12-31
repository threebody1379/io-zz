package io.zz.iam.tenant.service;

import io.zz.iam.tenant.entity.Tenant;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 租户域 Bean 转换器（组织已迁移至主数据，这里只保留租户映射）。
 */
@Mapper(componentModel = "spring", implementationName = "OrgBeanConverterImpl")
public interface OrgBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TenantService.TenantDTO fromTenant(Tenant tenant);
}
