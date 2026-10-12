package io.zz.agent.mcp.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.agent.mcp.entity.McpServer;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface McpServerMapper extends BaseMapper<McpServer> {
}
