package io.zz.agent.graph.factory.impl.flow;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.flow.builder.FlowGraphBuilder;
import com.alibaba.cloud.ai.graph.agent.flow.node.TransparentNode;
import com.alibaba.cloud.ai.graph.agent.flow.strategy.AbstractFlowGraphBuildingStrategy;
import com.alibaba.cloud.ai.graph.agent.flow.strategy.FlowGraphBuildingStrategy;
import com.alibaba.cloud.ai.graph.agent.hook.Hook;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import io.zz.agent.agent.entity.config.FlowConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * 可配置条件分支的图构建策略，图结构参考 SAA 的 {@code ConditionalGraphBuildingStrategy}：
 * <pre>
 * START → [beforeModel hooks] → 入口透明节点 → 条件节点 → 命中分支 / 默认出口 → [afterModel hooks] → END
 * </pre>
 * 条件节点按 {@link FlowConfig.Branch} 顺序逐个判定（关键字 / 表达式 / LLM 语义），命中第一个即路由。
 */
@Slf4j
public class RoutingGraphBuildingStrategy extends AbstractFlowGraphBuildingStrategy {

    /**
     * 条件节点写入/读取分支持的状态键
     */
    private static final String CONDITION_KEY = "_condition_result";

    /**
     * 未命中任何分支时的路由键
     */
    private static final String DEFAULT_BRANCH = "default";

    private final Map<String, Agent> branchAgents;

    private final List<FlowConfig.Branch> branches;

    private final ChatModel llmModel;

    private final String instruction;

    public RoutingGraphBuildingStrategy(Map<String, Agent> branchAgents,
                                        List<FlowConfig.Branch> branches,
                                        ChatModel llmModel,
                                        String instruction) {
        this.branchAgents = branchAgents;
        this.branches = branches;
        this.llmModel = llmModel;
        this.instruction = instruction;
    }

    @Override
    public String getStrategyType() {
        return "routing";
    }

    @Override
    protected void buildCoreGraph(FlowGraphBuilder.FlowGraphConfig config) throws GraphStateException {
        Agent rootAgent = getRootAgent();

        // 入口透明节点：条件判断的起点
        this.graph.addNode(rootAgent.name(), node_async(new TransparentNode()));

        // 条件节点：按各分支匹配器计算本次输入命中的分支
        String conditionNodeName = rootAgent.name() + "_condition";
        this.graph.addNode(conditionNodeName, node_async(new RoutingConditionNode(branches, llmModel, instruction)));
        this.graph.addEdge(rootAgent.name(), conditionNodeName);

        // 所有分支汇聚点：优先 afterModel 钩子，保证钩子只执行一次
        String convergencePoint = this.exitNode;
        if (!this.afterModelHooks.isEmpty()) {
            convergencePoint = Hook.getFullHookName(this.afterModelHooks.get(0)) + ".afterModel";
            String prevHook = convergencePoint;
            for (int i = 1; i < this.afterModelHooks.size(); i++) {
                String currentHook = Hook.getFullHookName(this.afterModelHooks.get(i)) + ".afterModel";
                this.graph.addEdge(prevHook, currentHook);
                prevHook = currentHook;
            }
            this.graph.addEdge(prevHook, this.exitNode);
        }

        Map<String, String> routingMap = new HashMap<>();
        for (Map.Entry<String, Agent> entry : branchAgents.entrySet()) {
            FlowGraphBuildingStrategy.addSubAgentNode(entry.getValue(), this.graph);
            this.graph.addEdge(entry.getValue().name(), convergencePoint);
            routingMap.put(entry.getKey(), entry.getValue().name());
        }
        routingMap.put(DEFAULT_BRANCH, this.exitNode);

        this.graph.addConditionalEdges(conditionNodeName,
                edge_async(state -> String.valueOf(state.value(CONDITION_KEY, DEFAULT_BRANCH))),
                routingMap);
    }

    @Override
    protected void connectAfterModelHooks() throws GraphStateException {
        // 分支需要汇聚到 afterModel 钩子，已在 buildCoreGraph 中连接
    }

    /**
     * 条件节点：按分支树顺序、依据各自的匹配器递归判定命中，返回命中的终终结点 agentCode（未命中返回 default）。
     * 命中容器分支（含 children）时继续在其子分支中二次分流；容器本身也可配置 agentCode 作为兜底。
     */
    private static class RoutingConditionNode implements NodeAction {

        private final List<FlowConfig.Branch> branches;
        private final ChatModel llmModel;
        private final String instruction;

        private RoutingConditionNode(List<FlowConfig.Branch> branches, ChatModel llmModel, String instruction) {
            this.branches = branches;
            this.llmModel = llmModel;
            this.instruction = instruction;
        }

        @Override
        public Map<String, Object> apply(OverAllState state) {
            String input = state.value("input", "").toString();
            LlmContext llm = new LlmContext();
            String matched = resolve(branches, input, llm);
            return Map.of(CONDITION_KEY, matched != null ? matched : DEFAULT_BRANCH);
        }

        /**
         * 递归解析分支树，返回命中的终终结点 agentCode；本层及子层均未命中返回 null。
         */
        private String resolve(List<FlowConfig.Branch> branches, String input, LlmContext llm) {
            for (FlowConfig.Branch branch : branches) {
                FlowConfig.MatcherType matcher = branch.getMatcher() == null
                        ? FlowConfig.MatcherType.KEYWORD : branch.getMatcher();
                boolean matched = switch (matcher) {
                    case KEYWORD -> matchKeyword(input, branch.getKeywords());
                    case EXPRESSION -> matchExpression(branch.getExpression(), input);
                    case LLM -> {
                        if (!llm.called) {
                            llm.chosen = callLlm(input);
                            llm.called = true;
                        }
                        yield branch.getAgentCode() != null
                                && branch.getAgentCode().equalsIgnoreCase(llm.chosen == null ? "" : llm.chosen.trim());
                    }
                };
                if (!matched) {
                    continue;
                }
                List<FlowConfig.Branch> children = branch.getChildren();
                if (children != null && !children.isEmpty()) {
                    String sub = resolve(children, input, llm);
                    if (sub != null) {
                        return sub;
                    }
                    // 子分支均未命中：若容器自带 agentCode 则兜底，否则继续尝试同级兄弟分支
                    if (StringUtils.hasText(branch.getAgentCode())) {
                        return branch.getAgentCode();
                    }
                } else {
                    return branch.getAgentCode();
                }
            }
            return null;
        }

        /**
         * LLM 路由结果缓存：一次条件求值内仅调用一次大模型。
         */
        private static class LlmContext {
            String chosen;
            boolean called;
        }

        private boolean matchKeyword(String input, List<String> keywords) {
            if (!StringUtils.hasLength(input) || keywords == null) {
                return false;
            }
            String low = input.toLowerCase();
            return keywords.stream()
                    .anyMatch(k -> k != null && !k.isEmpty() && low.contains(k.toLowerCase()));
        }

        /**
         * 表达式匹配（无第三方依赖的安全子集，变量为 {@code input} 字符串）：
         * <ul>
         *   <li>{@code input.contains("x")} / {@code input.toLowerCase().contains("x")}</li>
         *   <li>{@code input.matches("regex")}</li>
         *   <li>{@code input.equals("x")} / {@code input.startsWith("x")} / {@code input.endsWith("x")}</li>
         *   <li>{@code input.length() >|>=|<|<=|== N}</li>
         *   <li>{@code input.isEmpty()}</li>
         * </ul>
         */
        private boolean matchExpression(String expression, String input) {
            if (!StringUtils.hasText(expression)) {
                return false;
            }
            try {
                String expr = expression.trim();
                Matcher m;
                m = Pattern.compile("input\\.toLowerCase\\(\\)\\.contains\\((\"[^\"]*\"|'[^']*')\\)").matcher(expr);
                if (m.matches()) {
                    return input.toLowerCase().contains(unquote(m.group(1)));
                }
                m = Pattern.compile("input\\.contains\\((\"[^\"]*\"|'[^']*')\\)").matcher(expr);
                if (m.matches()) {
                    return input.contains(unquote(m.group(1)));
                }
                m = Pattern.compile("input\\.matches\\((\"[^\"]*\"|'[^']*')\\)").matcher(expr);
                if (m.matches()) {
                    return input.matches(unquote(m.group(1)));
                }
                m = Pattern.compile("input\\.equals\\((\"[^\"]*\"|'[^']*')\\)").matcher(expr);
                if (m.matches()) {
                    return input.equals(unquote(m.group(1)));
                }
                m = Pattern.compile("input\\.startsWith\\((\"[^\"]*\"|'[^']*')\\)").matcher(expr);
                if (m.matches()) {
                    return input.startsWith(unquote(m.group(1)));
                }
                m = Pattern.compile("input\\.endsWith\\((\"[^\"]*\"|'[^']*')\\)").matcher(expr);
                if (m.matches()) {
                    return input.endsWith(unquote(m.group(1)));
                }
                m = Pattern.compile("input\\.length\\(\\)\\s*(>=|<=|==|>|<)\\s*(\\d+)").matcher(expr);
                if (m.matches()) {
                    return compare(input.length(), m.group(1), Integer.parseInt(m.group(2)));
                }
                if (expr.equals("input.isEmpty()")) {
                    return input.isEmpty();
                }
                log.warn("FLOW 表达式不支持，已按未命中处理 expr={}", expr);
                return false;
            } catch (Exception e) {
                log.warn("FLOW 表达式求值失败 expr={} input={}", expression, input, e);
                return false;
            }
        }

        private String unquote(String s) {
            return s == null ? "" : s.substring(1, s.length() - 1);
        }

        private boolean compare(int left, String op, int right) {
            return switch (op) {
                case ">" -> left > right;
                case ">=" -> left >= right;
                case "<" -> left < right;
                case "<=" -> left <= right;
                case "==" -> left == right;
                default -> false;
            };
        }

        private String callLlm(String input) {
            if (llmModel == null) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("你是一个精确的路由分发器。根据用户诉求，从下面的分支中选择唯一最匹配的一个，")
                    .append("只输出该分支的代码（code），不要输出任何其它文字。\n分支列表：\n");
            for (FlowConfig.Branch branch : branches) {
                if (branch.getMatcher() == FlowConfig.MatcherType.LLM) {
                    sb.append("- code: ").append(branch.getAgentCode())
                            .append("，能力：")
                            .append(StringUtils.hasText(branch.getCapability()) ? branch.getCapability() : "（使用子智能体自身描述）")
                            .append("\n");
                }
            }
            if (StringUtils.hasText(instruction)) {
                sb.append("\n附加路由指令：").append(instruction).append("\n");
            }
            sb.append("\n用户诉求：\n").append(input).append("\n请只输出分支 code：");
            try {
                return ChatClient.create(llmModel).prompt()
                        .system("你是精确的路由分发器，只返回分支 code，不要解释。")
                        .user(sb.toString())
                        .call()
                        .content();
            } catch (Exception e) {
                log.warn("FLOW LLM 路由调用失败 input={}", input, e);
                return null;
            }
        }
    }
}
