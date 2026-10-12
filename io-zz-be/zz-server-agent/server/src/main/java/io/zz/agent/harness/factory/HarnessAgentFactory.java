package io.zz.agent.harness.factory;

import io.agentscope.harness.agent.HarnessAgent;
import io.zz.agent.agent.service.AgentDslService;

import java.util.Map;

/**
 * Harness 智能体工厂：按 AgentDsl 配置构建 AgentScope 2.0 {@link HarnessAgent}。
 * <p>
 * 与 graph 包的 {@code AgentFactory} 完全独立：返回类型为 HarnessAgent，
 * 调用方为 harness 侧的 Controller / Loader，不参与 Spring AI Alibaba 图编排。
 */
public interface HarnessAgentFactory {

    /**
     * 构建 HarnessAgent。
     *
     * @param agentDsl 智能体 DSL 配置
     * @param config   传播上下文（当前阶段预留，留空 Map 即可）
     * @return 运行期 {@link HarnessAgent}（线程安全，可按 agentCode 缓存复用）
     */
    HarnessAgent build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config);
}
