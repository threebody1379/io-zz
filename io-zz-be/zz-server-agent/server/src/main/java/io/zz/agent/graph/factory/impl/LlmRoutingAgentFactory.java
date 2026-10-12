package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.LlmRoutingAgent;
import io.zz.agent.agent.entity.config.LlmRoutingConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.DefaultAgentLoader;
import io.zz.agent.graph.factory.PropagationContext;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class LlmRoutingAgentFactory extends AbstractAgentFactory implements AgentFactory {

    private final DefaultAgentLoader defaultAgentLoader;

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {

        LlmRoutingConfig llmRoutingConfig = convertConfig(agentDsl.getConfig(), LlmRoutingConfig.class);
        if (llmRoutingConfig == null || CollectionUtils.isEmpty(llmRoutingConfig.getSubAgents())) {
            throw ResultCode.INVALID_PARAMS.toException("没有可路由的Agent");
        }
        // 路由提示词必须由框架内置生成（自动列出子智能体清单），此处不使用 systemPrompt；
        // 若配置了该字段则忽略并告警，提醒改用 instruction。
        if (StringUtils.hasText(llmRoutingConfig.getSystemPrompt())) {
            log.warn("LLM 路由智能体[{}]配置了 systemPrompt，该字段将被忽略：路由依赖框架内置的子智能体清单提示词，请改用 instruction 配置路由指令",
                    agentDsl.getCode());
        }
        List<LlmRoutingConfig.RoutingSubAgent> items = llmRoutingConfig.getSubAgents();
        // 为每个子智能体加载；若配置了 capability，则作为传播上下文覆盖其 description（仅影响路由展示）
        List<Agent> agents = items.stream()
                .map(item -> {
                    Map<String, Object> subConfig = StringUtils.hasText(item.getCapability())
                            ? PropagationContext.builder().description(item.getCapability()).build().toConfig()
                            : Map.of();
                    return defaultAgentLoader.loadAgentDTO(item.getCode(), subConfig).getAgent();
                })
                .toList();

        AbstractAgentFactory.AgentMeta agentMeta = buildAgentMeta(agentDsl, llmRoutingConfig);

        Agent built = LlmRoutingAgent.builder()
                .name(agentDsl.getCode())
                .description(agentDsl.getDescription())
                .model(agentMeta.getChatModel())
                .instruction(llmRoutingConfig.getInstruction())
                .fallbackAgent(llmRoutingConfig.getFallbackAgent())
                .saver(agentMeta.getSaver())
                .subAgents(agents)
                .hooks(agentMeta.getHooks())
                .build();

        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                .outputKey(null)
                .finalOutputKey(null)
                .build();
    }
}
