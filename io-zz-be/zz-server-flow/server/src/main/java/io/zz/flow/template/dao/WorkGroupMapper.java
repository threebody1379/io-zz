package io.zz.flow.template.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.flow.template.entity.WorkGroup;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作组 Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface WorkGroupMapper extends BaseMapper<WorkGroup> {
}
