package io.zz.agent.agent.entity.config;

import io.zz.agent.agent.entity.config.AgentModelConfig;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * LLM_ROUTING（LLM 路由）配置：由大模型根据子智能体的名称与简介决定调用哪个（可多个，多个时并行执行）。
 * <p>
 * 路由提示词由框架内置生成，会自动列出子智能体的名称与能力描述（{@link RoutingSubAgent#getCapability()}），
 * 并要求模型只返回精确的子智能体名称。不要自定义 systemPrompt，否则会覆盖内置清单、导致路由失效。
 * <p>
 * 子智能体可通过 {@link #subAgents} 为每一个单独指定「路由能力描述（capability）」，
 * 该描述会在构建子智能体时作为传播上下文覆盖其自身 DSL 的 description，仅影响路由展示、
 * 不改动子智能体自身真实配置。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LlmRoutingConfig extends AgentModelConfig implements IAgentConfig {

    /**
     * 可路由的子智能体列表（带可选的能力描述覆盖）。
     * code 为子智能体编码；capability 为路由时展示的能力描述，为空则使用子智能体自身 description。
     */
    List<RoutingSubAgent> subAgents;

    /**
     * 追加到用户消息后的路由指令，叠加在内置清单提示词之上；为空时框架使用内置指令
     */
    String instruction;

    /**
     * 兜底智能体编码（当前框架版本仅透传，未参与路由决策）
     */
    String fallbackAgent;

    /**
     * 路由子智能体项
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RoutingSubAgent {
        /**
         * 子智能体编码
         */
        String code;
        /**
         * 路由时展示的能力描述，覆盖子智能体自身 description；可为空
         */
        String capability;
    }
}
