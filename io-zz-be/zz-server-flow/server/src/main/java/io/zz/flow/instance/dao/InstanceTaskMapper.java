package io.zz.flow.instance.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.flow.instance.entity.InstanceTask;
import org.apache.ibatis.annotations.Mapper;

/**
 * 流程审批任务（办理记录）Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface InstanceTaskMapper extends BaseMapper<InstanceTask> {
}
