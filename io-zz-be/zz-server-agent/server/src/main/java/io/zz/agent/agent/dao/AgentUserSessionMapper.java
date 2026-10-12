package io.zz.agent.agent.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.agent.agent.entity.AgentUserSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface AgentUserSessionMapper extends BaseMapper<AgentUserSession> {
}
