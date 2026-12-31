package io.zz.mdm.region.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.region.domain.Region;
import org.apache.ibatis.annotations.Mapper;

/**
 * 行政区划主档（md_region）。实体继承 UpsertTenantEntity（含 tenant_id），由 TenantHandler 自动做行级隔离。
 */
@Mapper
public interface RegionMapper extends BaseMapper<Region> {
}
