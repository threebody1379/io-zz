package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.SupervisorAgent;
import io.zz.agent.agent.entity.config.SupervisorConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.DefaultAgentLoader;
import io.zz.agent.graph.factory.PropagationContext;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SupervisorAgentFactory extends AbstractAgentFactory implements AgentFactory {

    /**
     * 自动构建的主管智能体名称后缀
     */
    private static final String MAIN_AGENT_SUFFIX = "_main";

    private final DefaultAgentLoader defaultAgentLoader;

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {

        SupervisorConfig supervisorConfig = convertConfig(agentDsl.getConfig(), SupervisorConfig.class);
        if (supervisorConfig == null || CollectionUtils.isEmpty(supervisorConfig.getSubAgents())) {
            throw ResultCode.INVALID_PARAMS.toException("没有可调度的子Agent");
        }
        // 为每个子智能体加载；若配置了 capability，则作为传播上下文覆盖其 description（仅影响主管分派提示词展示）
        List<Agent> agents = supervisorConfig.getSubAgents().stream()
                .map(item -> {
                    Map<String, Object> subConfig = StringUtils.hasText(item.getCapability())
                            ? PropagationContext.builder().description(item.getCapability()).build().toConfig()
                            : Map.of();
                    return defaultAgentLoader.loadAgentDTO(item.getCode(), subConfig).getAgent();
                })
                .toList();

        AbstractAgentFactory.AgentMeta agentMeta = buildAgentMeta(agentDsl, supervisorConfig);

        Agent built = SupervisorAgent.builder()
                .name(agentDsl.getCode())
                .description(resolveDescription(agentDsl, config))
                .model(agentMeta.getChatModel())
                .mainAgent(buildMainAgent(agentDsl, supervisorConfig, agentMeta, agents))
                .saver(agentMeta.getSaver())
                .subAgents(agents)
                .hooks(agentMeta.getHooks())
                .build();

        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                // 主管节点名为顶层 code，主管输出也写在 code 键（见 buildMainAgent），故最终输出键取 code
                .outputKey(agentDsl.getCode())
                .finalOutputKey(agentDsl.getCode())
                .build();
    }

    /**
     * 用当前智能体的模型与提示词构建主管智能体（ReAct 形态），
     * 并把子智能体清单（含能力描述）与调度约定注入其指令。
     */
    private ReactAgent buildMainAgent(AgentDslService.AgentDslDTO agentDsl, SupervisorConfig config,
                                      AbstractAgentFactory.AgentMeta agentMeta, List<Agent> subAgents) {
        return ReactAgent.builder()
                .name(agentDsl.getCode() + MAIN_AGENT_SUFFIX)
                .description(agentDsl.getDescription())
                .model(agentMeta.getChatModel())
                .instruction(buildMainAgentInstruction(agentDsl, config, subAgents))
                .systemPrompt(config.getSystemPrompt())
                // 以主管智能体（即当前智能体）的 code 作为输出键，最终输出可被自身 code 取回
                .outputKey(agentDsl.getCode())
                .build();
    }

    /**
     * 框架要求主管智能体的回复是子Agent名称的 JSON 数组，提示词里必须交代清楚，
     * 因此在自定义提示词后追加调度约定。
     */
    private String buildMainAgentInstruction(AgentDslService.AgentDslDTO agentDsl, SupervisorConfig config, List<Agent> subAgents) {
        StringBuilder instruction = new StringBuilder();
        if (StringUtils.hasText(config.getSystemPrompt())) {
            instruction.append(config.getSystemPrompt()).append("\n\n");
        }
        instruction.append("你负责把任务分派给下列智能体，按需一个或多个：\n");
        for (Agent subAgent : subAgents) {
            instruction.append("- ").append(subAgent.name()).append("：").append(subAgent.description()).append("\n");
        }
        instruction.append("\n只输出一个 JSON 数组，元素为要执行的智能体名称，例如 [\"")
                .append(subAgents.get(0).name())
                .append("\"]；任务已经完成时输出 [\"FINISH\"]。");
        return instruction.toString();
    }
}
