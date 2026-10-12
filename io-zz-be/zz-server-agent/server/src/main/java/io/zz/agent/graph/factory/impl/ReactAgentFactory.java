package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.Builder;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import io.zz.agent.agent.entity.config.ReActConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.PropagationContext;
import io.zz.agent.agent.service.AgentDslService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class ReactAgentFactory extends AbstractAgentFactory implements AgentFactory {

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {
        ReActConfig reActConfig = convertConfig(agentDsl.getConfig(), ReActConfig.class);
        AbstractAgentFactory.AgentMeta agentMeta = buildAgentMeta(agentDsl, reActConfig);

        // 解析传播上下文：指令优先取 context，缺省回退到系统的 systemPrompt
        PropagationContext propagation = PropagationContext.from(config);
        String instruction = StringUtils.hasText(propagation.getInstruction())
                ? propagation.getInstruction()
                : reActConfig.getSystemPrompt();

        Builder builder = ReactAgent.builder()
                .name(agentDsl.getCode())
                .model(agentMeta.getChatModel())
                .description(resolveDescription(agentDsl, config))
                .instruction(instruction)
                .systemPrompt(reActConfig.getSystemPrompt())
                .saver(agentMeta.getSaver())
                .tools(agentMeta.getTools())
                .hooks(agentMeta.getHooks());
        // 作为子节点时按传播上下文调整形态
        if (Boolean.TRUE.equals(propagation.getIncludeContents())) {
            builder.includeContents(true);
        }
        // 以自身 code 作为输出键，使自身输出可直接作为状态键取回
        String outputKey = agentDsl.getCode();
        builder.outputKey(outputKey);

        Agent built = builder.build();
        // ReAct 为叶子形态，无下层子智能体
        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                .outputKey(outputKey)
                .finalOutputKey(null)
                .build();
    }

}
