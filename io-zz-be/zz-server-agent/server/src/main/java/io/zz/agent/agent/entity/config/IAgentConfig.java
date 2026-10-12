package io.zz.agent.agent.entity.config;

/**
 * 智能体形态配置标记接口：每种 {@link io.zz.agent.agent.entity.AgentDsl.Type}
 * 对应的私有配置类都实现本接口，便于 {@code AgentDsl.Type#getConfigClass()} 统一引用与装配时反序列化。
 */
public interface IAgentConfig {
}
