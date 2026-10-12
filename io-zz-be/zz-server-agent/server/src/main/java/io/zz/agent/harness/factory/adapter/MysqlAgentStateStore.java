package io.zz.agent.harness.factory.adapter;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.state.State;
import io.agentscope.core.util.JsonUtils;
import io.zz.agent.harness.dao.AgentStateMapper;
import io.zz.agent.harness.entity.AgentStateRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AgentScope 状态存储的 MySQL 实现：替代默认 {@code JsonFileAgentStateStore}，
 * 把 AgentState / ToolContextState / TaskContextState / PlanModeContextState 落 MySQL。
 * <p>
 * 表 {@code harness_agent_state} 需预先创建，DDL 见 {@code agent.sql}。
 * 序列化复用 AgentScope 的 {@code JsonUtils.getJsonCodec()}，保证与文件实现字节一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MysqlAgentStateStore implements AgentStateStore {

    private final AgentStateMapper mapper;

    @Override
    public void save(String agentId, String sessionId, String key, State state) {
        if (state == null) {
            return;
        }
        String json = JsonUtils.getJsonCodec().toJson(state);
        upsert(agentId, sessionId, key, json, false);
    }

    @Override
    public void save(String agentId, String sessionId, String key, List<? extends State> states) {
        if (states == null) {
            return;
        }
        // JSON Lines：每行一个状态对象，与 JsonFileAgentStateStore 格式一致
        StringBuilder sb = new StringBuilder();
        for (State state : states) {
            sb.append(JsonUtils.getJsonCodec().toJson(state)).append('\n');
        }
        upsert(agentId, sessionId, key, sb.toString(), true);
    }

    @Override
    public <T extends State> Optional<T> get(String agentId, String sessionId, String key, Class<T> clazz) {
        AgentStateRecord record = mapper.selectOne(new LambdaQueryWrapper<AgentStateRecord>()
                .eq(AgentStateRecord::getAgentId, agentId)
                .eq(AgentStateRecord::getSessionId, sessionId)
                .eq(AgentStateRecord::getStateKey, key)
                .last("LIMIT 1"));
        if (record == null || record.getStateData() == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(JsonUtils.getJsonCodec().fromJson(record.getStateData(), clazz));
        } catch (Exception e) {
            log.warn("反序列化状态失败 agentId={} sessionId={} key={}", agentId, sessionId, key, e);
            return Optional.empty();
        }
    }

    @Override
    public <T extends State> List<T> getList(String agentId, String sessionId, String key, Class<T> clazz) {
        AgentStateRecord record = mapper.selectOne(new LambdaQueryWrapper<AgentStateRecord>()
                .eq(AgentStateRecord::getAgentId, agentId)
                .eq(AgentStateRecord::getSessionId, sessionId)
                .eq(AgentStateRecord::getStateKey, key)
                .last("LIMIT 1"));
        if (record == null || record.getStateData() == null) {
            return Collections.emptyList();
        }
        // JSON Lines：逐行反序列化，避免 TypeReference 泛型擦除
        List<T> result = new ArrayList<>();
        for (String line : record.getStateData().split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            try {
                T item = JsonUtils.getJsonCodec().fromJson(line, clazz);
                if (item != null) {
                    result.add(item);
                }
            } catch (Exception e) {
                log.warn("反序列化状态列表行失败 agentId={} sessionId={} key={}", agentId, sessionId, key, e);
            }
        }
        return result;
    }

    @Override
    public boolean exists(String agentId, String sessionId) {
        Long count = mapper.selectCount(new LambdaQueryWrapper<AgentStateRecord>()
                .eq(AgentStateRecord::getAgentId, agentId)
                .eq(AgentStateRecord::getSessionId, sessionId));
        return count != null && count > 0;
    }

    @Override
    public void delete(String agentId, String sessionId) {
        mapper.delete(new LambdaQueryWrapper<AgentStateRecord>()
                .eq(AgentStateRecord::getAgentId, agentId)
                .eq(AgentStateRecord::getSessionId, sessionId));
    }

    @Override
    public void delete(String agentId, String sessionId, String key) {
        mapper.delete(new LambdaQueryWrapper<AgentStateRecord>()
                .eq(AgentStateRecord::getAgentId, agentId)
                .eq(AgentStateRecord::getSessionId, sessionId)
                .eq(AgentStateRecord::getStateKey, key));
    }

    @Override
    public Set<String> listSessionIds(String agentId) {
        List<AgentStateRecord> records = mapper.selectList(new LambdaQueryWrapper<AgentStateRecord>()
                .select(AgentStateRecord::getSessionId)
                .eq(AgentStateRecord::getAgentId, agentId));
        return records.stream()
                .map(AgentStateRecord::getSessionId)
                .collect(Collectors.toSet());
    }

    private void upsert(String agentId, String sessionId, String key, String json, boolean isList) {
        AgentStateRecord existing = mapper.selectOne(new LambdaQueryWrapper<AgentStateRecord>()
                .eq(AgentStateRecord::getAgentId, agentId)
                .eq(AgentStateRecord::getSessionId, sessionId)
                .eq(AgentStateRecord::getStateKey, key)
                .last("LIMIT 1"));
        if (existing != null) {
            existing.setStateData(json);
            existing.setIsList(isList);
            mapper.updateById(existing);
        } else {
            mapper.insert(AgentStateRecord.builder()
                    .agentId(agentId)
                    .sessionId(sessionId)
                    .stateKey(key)
                    .stateData(json)
                    .isList(isList)
                    .build());
        }
    }
}
