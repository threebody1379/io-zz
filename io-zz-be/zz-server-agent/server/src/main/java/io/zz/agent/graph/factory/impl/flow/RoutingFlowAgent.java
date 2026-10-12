package io.zz.agent.graph.factory.impl.flow;

import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.FlowAgent;
import com.alibaba.cloud.ai.graph.agent.flow.builder.FlowAgentBuilder;
import com.alibaba.cloud.ai.graph.agent.flow.builder.FlowGraphBuilder;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import io.zz.agent.agent.entity.config.FlowConfig;
import org.springframework.ai.chat.model.ChatModel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可配置条件分支工作流：按各分支的 {@link FlowConfig.MatcherType}（关键字 / 表达式 / LLM 语义）判定命中分支。
 * <p>
 * SAA 的 {@code FlowAgent} 是抽象基类，条件分支仅内置了写死条件的 {@code ConditionEvaluator}，
 * 这里按同样的图结构（入口透明节点 → 条件节点 → 分支节点 → 出口）实现可配置、可混用的条件分支。
 */
public class RoutingFlowAgent extends FlowAgent {

    /**
     * 分支标识 -> 分支智能体
     */
    private final Map<String, Agent> branchAgents;

    /**
     * 分支配置（顺序即判定优先级）
     */
    private final List<FlowConfig.Branch> branches;

    /**
     * LLM 语义分支使用的模型（无 LLM 分支时为 null）
     */
    private final ChatModel llmModel;

    /**
     * LLM 路由附加指令
     */
    private final String instruction;

    private RoutingFlowAgent(Builder builder) {
        super(builder.name, builder.description, builder.compileConfig, builder.subAgents,
                builder.stateSerializer, builder.executor, builder.hooks);
        this.branchAgents = builder.branchAgents;
        this.branches = builder.branches;
        this.llmModel = builder.llmModel;
        this.instruction = builder.instruction;
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    protected StateGraph buildSpecificGraph(FlowGraphBuilder.FlowGraphConfig config) throws GraphStateException {
        RoutingGraphBuildingStrategy strategy =
                new RoutingGraphBuildingStrategy(branchAgents, branches, llmModel, instruction);
        strategy.validateConfig(config);
        return strategy.buildGraph(config);
    }

    public static class Builder extends FlowAgentBuilder<RoutingFlowAgent, Builder> {

        /**
         * 终结节点的智能体（按 agentCode 索引），由工厂递归收集全树的叶子分支得到
         */
        private final Map<String, Agent> branchAgents = new LinkedHashMap<>();

        /**
         * 分支树（可嵌套 children），条件节点据此递归判定命中
         */
        private List<FlowConfig.Branch> branches = new ArrayList<>();

        private ChatModel llmModel;

        private String instruction;

        /**
         * 设置完整分支树（可嵌套）
         */
        public Builder branches(List<FlowConfig.Branch> branches) {
            this.branches = branches;
            return self();
        }

        /**
         * 设置递归收集得到的终终结点智能体（按 agentCode 索引），同时作为子智能体集合
         */
        public Builder branchAgents(Map<String, Agent> branchAgents) {
            this.branchAgents.putAll(branchAgents);
            this.subAgents = List.copyOf(this.branchAgents.values());
            return self();
        }

        public Builder llmModel(ChatModel llmModel) {
            this.llmModel = llmModel;
            return self();
        }

        public Builder instruction(String instruction) {
            this.instruction = instruction;
            return self();
        }

        @Override
        protected Builder self() {
            return this;
        }

        @Override
        protected void validate() {
            super.validate();
            if (branchAgents.isEmpty()) {
                throw new IllegalArgumentException("Conditional flow requires at least one branch");
            }
        }

        @Override
        public RoutingFlowAgent doBuild() {
            validate();
            return new RoutingFlowAgent(this);
        }
    }
}
