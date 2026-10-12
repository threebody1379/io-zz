package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.LoopAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.loop.LoopMode;
import com.alibaba.cloud.ai.graph.agent.flow.agent.loop.LoopStrategy;
import io.zz.agent.agent.entity.config.LoopConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.DefaultAgentLoader;
import io.zz.agent.graph.factory.impl.loop.LoopArrayConverter;
import io.zz.agent.graph.factory.impl.loop.LoopConditionPredicate;
import io.zz.agent.graph.factory.impl.loop.MaxCountConditionLoopStrategy;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@Component
@RequiredArgsConstructor
public class LoopAgentFactory extends AbstractAgentFactory implements AgentFactory {

    private final DefaultAgentLoader defaultAgentLoader;

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {

        LoopConfig loopConfig = convertConfig(agentDsl.getConfig(), LoopConfig.class);
        if (loopConfig == null || !StringUtils.hasText(loopConfig.getSubAgentCode())) {
            throw ResultCode.INVALID_PARAMS.toException("循环执行必须指定子Agent");
        }
        Agent subAgent = defaultAgentLoader.loadAgentDTO(loopConfig.getSubAgentCode()).getAgent();

        Agent built = LoopAgent.builder()
                .name(agentDsl.getCode())
                .description(resolveDescription(agentDsl, config))
                .saver(getSaver(agentDsl.getSaverType()))
                .subAgent(subAgent)
                .loopStrategy(toLoopStrategy(loopConfig))
                .hooks(buildHooks(agentDsl))
                .build();

        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                .outputKey(null)
                .finalOutputKey(null)
                .build();
    }

    private LoopStrategy toLoopStrategy(LoopConfig config) {
        LoopConfig.Mode mode = config.getMode() == null ? LoopConfig.Mode.COUNT : config.getMode();
        return switch (mode) {
            case COUNT -> {
                Integer maxCount = config.getMaxCount();
                if (maxCount == null || maxCount < 1) {
                    throw ResultCode.INVALID_PARAMS.toException("循环执行的次数必须大于0");
                }
                yield LoopMode.count(maxCount);
            }
            case ARRAY -> LoopMode.array(new LoopArrayConverter(config.getArray()));
            case CONDITION -> {
                LoopConfig.Condition condition = config.getCondition();
                validateCondition(condition);
                int maxCount = config.getMaxCount() == null
                        ? LoopStrategy.ITERABLE_ELEMENT_COUNT : config.getMaxCount();
                yield new MaxCountConditionLoopStrategy(new LoopConditionPredicate(condition), maxCount);
            }
        };
    }

    /**
     * 校验 CONDITION 终止条件：必须配置匹配内容，REGEX 时正则必须可编译，避免运行到循环里才报错。
     */
    private void validateCondition(LoopConfig.Condition condition) {
        if (condition == null || !StringUtils.hasText(condition.getValue())) {
            throw ResultCode.INVALID_PARAMS.toException("CONDITION 循环必须配置终止条件的匹配内容");
        }
        if (condition.getMatch() == LoopConfig.Match.REGEX) {
            try {
                Pattern.compile(condition.getValue());
            } catch (PatternSyntaxException e) {
                throw ResultCode.INVALID_PARAMS.toException("CONDITION 循环的正则表达式非法：" + e.getDescription());
            }
        }
    }
}
