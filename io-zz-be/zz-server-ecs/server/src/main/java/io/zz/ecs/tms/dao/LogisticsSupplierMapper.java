package io.zz.ecs.tms.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface LogisticsSupplierMapper extends BaseMapper<LogisticsSupplier> {
}
