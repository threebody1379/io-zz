package io.zz.iam.tenant.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.iam.tenant.entity.Tenant;
import org.apache.ibatis.annotations.Mapper;

/**
 * 租户Mapper
 */
@Mapper
public interface TenantMapper extends BaseMapper<Tenant> {
}
