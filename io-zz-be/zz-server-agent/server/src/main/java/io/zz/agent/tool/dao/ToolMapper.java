package io.zz.agent.tool.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.agent.tool.entity.Tool;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface ToolMapper extends BaseMapper<Tool> {
}
