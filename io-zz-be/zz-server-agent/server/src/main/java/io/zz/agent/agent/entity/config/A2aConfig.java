package io.zz.agent.agent.entity.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A2A（远程智能体）配置：通过 AgentCard 地址接入远端 A2A 服务。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class A2aConfig implements IAgentConfig {

    /**
     * 系统提示词（作为远端 Agent 的 instruction 透传）
     */
    String systemPrompt;

    /**
     * 远端 A2A 服务基地址（AgentCard 由此地址与 {@link #agentCardPath} 解析得到），必填
     */
    String url;

    /**
     * AgentCard 相对路径，为空时使用 A2A 协议默认值 {@code /.well-known/agent.json}。
     * 以 {@code /} 开头按根路径解析（会丢弃 {@link #url} 的路径部分），否则相对 {@link #url} 解析。
     * <p>
     * 例如服务端只在 {@code /.well-known/agent-card.json} 暴露卡片时填该值即可。
     */
    String agentCardPath;

    /**
     * 是否与远端共享当前会话状态，默认 true
     */
    Boolean shareState;
}
