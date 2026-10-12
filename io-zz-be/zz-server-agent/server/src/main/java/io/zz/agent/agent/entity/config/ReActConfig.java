package io.zz.agent.agent.entity.config;

import io.zz.agent.agent.entity.config.AgentModelConfig;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * ReAct 智能体配置：可选的 JSON Schema，约束模型输出结构。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReActConfig extends AgentModelConfig implements IAgentConfig {
    Map<String, Object> outputSchema;
}
