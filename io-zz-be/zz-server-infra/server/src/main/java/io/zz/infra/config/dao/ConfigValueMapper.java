package io.zz.infra.config.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.config.entity.ConfigValue;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 * <p>
 * 表无 tenant_id 列，租户拦截器按实体是否含 tenantId 字段自动放行（见 TenantHandler.ignoreTable）。
 */
@Mapper
public interface ConfigValueMapper extends BaseMapper<ConfigValue> {
}
