package io.zz.infra.dts.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.dts.entity.DtsTask;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface DtsTaskMapper extends BaseMapper<DtsTask> {
}
