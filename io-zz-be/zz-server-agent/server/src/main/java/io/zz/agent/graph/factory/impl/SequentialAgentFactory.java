package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.SequentialAgent;
import io.zz.agent.agent.entity.config.SequentialConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.DefaultAgentLoader;
import io.zz.agent.graph.factory.PropagationContext;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class SequentialAgentFactory extends AbstractAgentFactory implements AgentFactory {

    /**
     * INSTRUCTION 模式的默认注入模板，{@code {output}} 占位上一个 Agent 的输出 key
     */
    private static final String DEFAULT_PASS_RESULT_TEMPLATE = "上一个 Agent 的输出：\n{output}\n\n";

    private final DefaultAgentLoader defaultAgentLoader;

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {

        SequentialConfig sequentialConfig = convertConfig(agentDsl.getConfig(), SequentialConfig.class);
        if (CollectionUtils.isEmpty(sequentialConfig.getSubAgentCodes())) {
            throw ResultCode.INVALID_PARAMS.toException("没有需要执行的Agent");
        }
        SequentialConfig.PassResultMode mode = Objects.requireNonNullElse(
                sequentialConfig.getPassResultMode(), SequentialConfig.PassResultMode.NONE);
        List<String> codes = sequentialConfig.getSubAgentCodes();

        // 三种结果传递模式分别构建子 Agent 列表，均通过 loadAgent(code, config) 获取：
        // 先 build 传播上下文，再取获取，构建期注入；缓存键 (code, configHash) 与默认实例互不覆盖。
        List<Agent> agents = switch (mode) {
            case NONE -> buildNone(codes);
            case INCLUDE_CONTENTS -> buildIncludeContents(codes);
            case INSTRUCTION -> buildInstruction(codes, StringUtils.hasText(sequentialConfig.getPassResultTemplate())
                    ? sequentialConfig.getPassResultTemplate()
                    : DEFAULT_PASS_RESULT_TEMPLATE);
        };

        Agent built = SequentialAgent.builder()
                .name(agentDsl.getCode())
                .description(resolveDescription(agentDsl, config))
                .saver(getSaver(agentDsl.getSaverType()))
                .subAgents(agents)
                .hooks(buildHooks(agentDsl))
                .build();

        // 若配置以最后一个子智能体作为输出：以链路中实际最后一个（被纳入的）子智能体 code 作为最终输出键。
        // INSTRUCTION 模式下被跳过的子智能体不计入，避免 finalOutputKey 指向未构建的编码。
        String finalOutputKey = Boolean.TRUE.equals(sequentialConfig.getOutputLast()) && !agents.isEmpty()
                ? agents.get(agents.size() - 1).name() : null;

        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                .outputKey(null)
                .finalOutputKey(finalOutputKey)
                .build();
    }

    /**
     * NONE：子 Agent 之间不传递结果，直接复用默认实例（无传播上下文），不额外占用缓存。
     */
    private List<Agent> buildNone(List<String> codes) {
        List<Agent> agents = new ArrayList<>(codes.size());
        for (String code : codes) {
            agents.add(defaultAgentLoader.loadAgentDTO(code).getAgent());
        }
        return agents;
    }

    /**
     * INCLUDE_CONTENTS：每个子 Agent 透传上游消息（框架 includeContents 开关）。
     */
    private List<Agent> buildIncludeContents(List<String> codes) {
        List<Agent> agents = new ArrayList<>(codes.size());
        for (String code : codes) {
            PropagationContext ctx = PropagationContext.builder()
                    .includeContents(true)
                    .build();
            agents.add(defaultAgentLoader.loadAgentDTO(code, ctx.toConfig()).getAgent());
        }
        return agents;
    }

    /**
     * INSTRUCTION：子 Agent 之间以指令方式传递结果。
     * <ul>
     *   <li>仅纳入「可传播」的子 Agent（当前为 ReAct：既能以自身 code 写入状态、又能接收注入的指令）；</li>
     *   <li>不可传播（如组合体 / A2A，无法承接上游注入的指令）的子 Agent 直接跳过，不参与链路；</li>
     *   <li>下游引用上一个被纳入 Agent 的输出（{@code {output}} → {@code {<prevPropagatedCode>}}）。</li>
     * </ul>
     */
    private List<Agent> buildInstruction(List<String> codes, String template) {
        List<Agent> agents = new ArrayList<>(codes.size());
        // 记录上一个被纳入（可传播）的子 Agent code，供下游指令引用其输出
        String lastPropagatedCode = null;
        for (String code : codes) {
            Agent self = defaultAgentLoader.loadAgentDTO(code).getAgent();
            // 无法承接指令传播（没有注入指令能力）的子 Agent 跳过，不参与 INSTRUCTION 链路
            if (!canPropagate(self)) {
                continue;
            }
            PropagationContext ctx = PropagationContext.builder().build();
            // 下游：注入指令，引用上一个被纳入 Agent 的输出（以自身 code 作为状态键）
            if (lastPropagatedCode != null) {
                String placeholder = "{" + lastPropagatedCode + "}";
                String originalInstruction = Objects.requireNonNullElse(((ReactAgent) self).instruction(), "");
                ctx.setInstruction(template.replace("{output}", placeholder) + originalInstruction);
            }
            // 再通过 loadAgent(code, config) 获取
            agents.add(defaultAgentLoader.loadAgentDTO(code, ctx.toConfig()).getAgent());
            lastPropagatedCode = code;
        }
        if (agents.isEmpty()) {
            throw ResultCode.INVALID_PARAMS.toException("结果向下传递(INSTRUCTION)没有可传播(ReAct)的子Agent");
        }
        return agents;
    }

    /**
     * 是否可承接 INSTRUCTION 模式的指令传播：需既能以自身 code 将输出写入状态（供下游引用），
     * 又能接收传播上下文注入的指令。框架内当前仅 {@link ReactAgent} 同时满足。
     */
    private boolean canPropagate(Agent agent) {
        return agent instanceof ReactAgent;
    }
}
