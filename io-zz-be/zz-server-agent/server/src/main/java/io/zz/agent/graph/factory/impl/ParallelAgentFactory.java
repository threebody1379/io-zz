package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.BaseAgent;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.ParallelAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.SequentialAgent;
import io.zz.agent.agent.entity.config.ParallelConfig;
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
import java.util.Objects;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ParallelAgentFactory extends AbstractAgentFactory implements AgentFactory {
    /**
     * 合并 agent 指令前缀：把各并行子 Agent 的输出键列在其后，供占位符解析为可读文本
     */
    private static final String MERGE_INSTRUCTION_PREFIX = "以下是各并行子 Agent 的输出，请综合后给出最终答复：\n";

    /**
     * 框架限制：并行子智能体数量
     */
    private static final int MIN_SUB_AGENTS = 2;
    private static final int MAX_SUB_AGENTS = 10;

    /**
     * 包裹并行体的顺序体：并行体名称后缀，避免与顶层（顺序体）同名导致图节点冲突
     */
    private static final String PARALLEL_SUFFIX = "_parallel";

    private final DefaultAgentLoader defaultAgentLoader;

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {

        ParallelConfig parallelConfig = convertConfig(agentDsl.getConfig(), ParallelConfig.class);
        if (parallelConfig == null || CollectionUtils.isEmpty(parallelConfig.getSubAgentCodes())) {
            throw ResultCode.INVALID_PARAMS.toException("没有需要并行执行的Agent");
        }
        if (parallelConfig.getSubAgentCodes().size() < MIN_SUB_AGENTS || parallelConfig.getSubAgentCodes().size() > MAX_SUB_AGENTS) {
            throw ResultCode.INVALID_PARAMS.toException("并行执行需要{}~{}个子Agent，当前为{}",
                    MIN_SUB_AGENTS, MAX_SUB_AGENTS, parallelConfig.getSubAgentCodes().size());
        }

        List<Agent> agents = parallelConfig.getSubAgentCodes().stream()
                .map(code -> defaultAgentLoader.loadAgentDTO(code).getAgent())
                .toList();
        // 框架限制：并行子智能体只能是 BaseAgent（ReAct / A2A），FlowAgent 不能直接并行
        agents.stream()
                .filter(agent -> !(agent instanceof BaseAgent))
                .findFirst()
                .ifPresent(agent -> {
                    throw ResultCode.INVALID_PARAMS.toException("并行执行的子Agent[]不是可独立执行的形态", agent.name());
                });

        // 是否要再套一层顺序体做「并行结果 -> 合并 agent」的二次汇总
        boolean needMerge = StringUtils.hasText(parallelConfig.getMergeAgentCode());
        // 需要合并时并行体加后缀：它会被包裹进同码的顺序体，重名会导致图节点冲突
        String parallelName = needMerge ? agentDsl.getCode() + PARALLEL_SUFFIX : agentDsl.getCode();

        // 并行结果写到并行体自身名称键，使下游合并 agent 可通过 {<parallelName>} 引用
        Agent parallel = ParallelAgent.builder()
                .name(parallelName)
                .description(resolveDescription(agentDsl, config))
                .saver(getSaver(agentDsl.getSaverType()))
                .subAgents(agents)
                .hooks(buildHooks(agentDsl))
                .mergeStrategy(toMergeStrategy(parallelConfig))
                .mergeOutputKey(parallelName)
                .maxConcurrency(parallelConfig.getMaxConcurrency())
                .build();

        // 未配置合并 agent：直接返回并行体
        if (!needMerge) {
            return AgentFactory.AgentDTO.builder()
                    .agent(parallel)
                    .type(agentDsl.getType())
                    .agentCode(agentDsl.getCode())
                    .outputKey(parallelName)
                    .finalOutputKey(null)
                    .build();
        }

        // 配置了合并 agent：以「并行体 + 合并 agent」组成顺序体返回，
        // 顺序体名称沿用当前智能体 code（顶层身份），并行体用后缀区分，避免节点重名。
        String mergeAgentCode = parallelConfig.getMergeAgentCode();
        Agent mergeAgent = buildMergeAgent(mergeAgentCode, parallelConfig.getSubAgentCodes());
        Agent built = SequentialAgent.builder()
                .name(agentDsl.getCode())
                .description(resolveDescription(agentDsl, config))
                .saver(getSaver(agentDsl.getSaverType()))
                .subAgents(List.of(parallel, mergeAgent))
                .hooks(buildHooks(agentDsl))
                .build();

        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                .outputKey(null)
                .finalOutputKey(mergeAgentCode)
                .build();
    }

    /**
     * 构建合并 agent：并行子 Agent 的输出在父级状态中以各自 code 为键、值为可读的
     * {@code AssistantMessage}（框架在占位符渲染时调用 {@code getText()}）。因此把各子 Agent 的输出键
     * 注入合并 agent 的指令（{@code {<subAgentCode>}}），即可让合并 agent 拿到并行结果做最终汇总。
     * <p>
     * 仅 ReAct 可承载注入指令；其它形态退化为透传消息（{@code includeContents}）。
     */
    private Agent buildMergeAgent(String mergeAgentCode, List<String> subAgentCodes) {
        PropagationContext.PropagationContextBuilder ctx = PropagationContext.builder();
        Agent mergeAgent = defaultAgentLoader.loadAgentDTO(mergeAgentCode).getAgent();
        if (mergeAgent instanceof ReactAgent reactAgent) {
            String refs = subAgentCodes.stream()
                    .map(code -> "{" + code + "}")
                    .collect(Collectors.joining("\n"));
            String originalInstruction = Objects.requireNonNullElse(reactAgent.instruction(), "");
            ctx.instruction(MERGE_INSTRUCTION_PREFIX + refs + "\n\n" + originalInstruction);
        } else {
            ctx.includeContents(true);
        }
        return defaultAgentLoader.loadAgentDTO(mergeAgentCode, ctx.build().toConfig()).getAgent();
    }


    private ParallelAgent.MergeStrategy toMergeStrategy(ParallelConfig config) {
        ParallelConfig.MergeStrategy strategy = config.getMergeStrategy() == null
                ? ParallelConfig.MergeStrategy.DEFAULT
                : config.getMergeStrategy();
        return switch (strategy) {
            case LIST -> new ParallelAgent.ListMergeStrategy();
            case CONCATENATION -> new ParallelAgent.ConcatenationMergeStrategy(
                    StringUtils.hasText(config.getSeparator()) ? config.getSeparator() : "\n");
            case DEFAULT -> new ParallelAgent.DefaultMergeStrategy();
        };
    }
}
