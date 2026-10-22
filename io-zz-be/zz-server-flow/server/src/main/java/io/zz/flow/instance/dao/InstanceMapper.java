package io.zz.flow.instance.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.flow.instance.entity.Instance;
import org.apache.ibatis.annotations.Mapper;

/**
 * 流程实例（申请单）Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface InstanceMapper extends BaseMapper<Instance> {
}
