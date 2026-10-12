package io.zz.infra.region.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.region.domain.Region;
import org.apache.ibatis.annotations.Mapper;

/**
 * 行政区划表（region）为全局公共基础数据，无 tenant_id 列，不做租户行级隔离。
 */
@Mapper
public interface RegionMapper extends BaseMapper<Region> {
}
