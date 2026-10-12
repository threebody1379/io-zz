package io.zz.agent.harness.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.agent.harness.entity.AgentStateRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AgentStateMapper extends BaseMapper<AgentStateRecord> {
}
