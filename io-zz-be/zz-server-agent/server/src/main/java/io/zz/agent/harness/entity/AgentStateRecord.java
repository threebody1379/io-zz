package io.zz.agent.harness.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * AgentScope 智能体状态存储记录：替代默认 {@code JsonFileAgentStateStore}，
 * 把会话状态（AgentState / ToolContextState / TaskContextState / PlanModeContextState）落 MySQL。
 * <p>
 * 状态序列化为 JSON 存储，{@code is_list} 区分单值与列表值。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("harness_agent_state")
public class AgentStateRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * AgentScope agentId（= 智能体 code）
     */
    private String agentId;

    /**
     * 会话 id（= RuntimeContext.sessionId）
     */
    private String sessionId;

    /**
     * 状态键（如 AgentState 的 key 为 "agent"）
     */
    private String stateKey;

    /**
     * 状态 JSON 数据
     */
    private String stateData;

    /**
     * 是否列表状态
     */
    private Boolean isList;

    private LocalDateTime createTime;

    private LocalDateTime modifyTime;
}
