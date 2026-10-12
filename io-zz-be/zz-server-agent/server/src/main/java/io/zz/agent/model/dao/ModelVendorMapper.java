package io.zz.agent.model.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.agent.model.entity.ModelVendor;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface ModelVendorMapper extends BaseMapper<ModelVendor> {
}
