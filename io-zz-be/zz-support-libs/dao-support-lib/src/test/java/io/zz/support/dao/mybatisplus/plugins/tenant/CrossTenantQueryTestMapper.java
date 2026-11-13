package io.zz.support.dao.mybatisplus.plugins.tenant;

/**
 * 测试用 Mapper：仅用于验证 {@link TenantInterceptor} 按 {@link IgnoreTenantSelect} 注解识别放行。
 */
public interface CrossTenantQueryTestMapper {

    @IgnoreTenantSelect
    Long count();
}
