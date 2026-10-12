package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import io.zz.agent.agent.entity.config.FlowConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.DefaultAgentLoader;
import io.zz.agent.graph.factory.impl.flow.RoutingFlowAgent;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.model.service.ModelSelector;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class FlowAgentFactory extends AbstractAgentFactory {

    private final DefaultAgentLoader defaultAgentLoader;
    private final ModelSelector modelSelector;

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {

        FlowConfig flowConfig = convertConfig(agentDsl.getConfig(), FlowConfig.class);
        if (flowConfig == null || CollectionUtils.isEmpty(flowConfig.getBranches())) {
            throw ResultCode.INVALID_PARAMS.toException("没有配置工作流分支");
        }

        // 存在 LLM 语义分支时，必须且按需加载路由模型
        boolean hasLlm = containsLlm(flowConfig.getBranches());
        ChatModel llmModel = null;
        if (hasLlm) {
            Zssert.checkStringNotEmpty(flowConfig.getCredentialCode(),
                    "LLM 语义分支必须配置模型凭证(credentialCode)");
            llmModel = modelSelector.getModelByCode(ModelSelector.GetModelReq.builder()
                            .credentialCode(flowConfig.getCredentialCode())
                            .modelCode(flowConfig.getModelCode())
                            .build())
                    .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException(
                            "找不到模型[]-[]", flowConfig.getCredentialCode(), flowConfig.getModelCode()));
        }

        // 递归收集全树的终终结点智能体（按 agentCode 去重），并校验各分支匹配器参数
        Map<String, Agent> terminalAgents = new LinkedHashMap<>();
        Set<String> seenCodes = new HashSet<>();
        collectTerminals(flowConfig.getBranches(), seenCodes, terminalAgents);

        RoutingFlowAgent.Builder builder = RoutingFlowAgent.builder()
                .name(agentDsl.getCode())
                .description(resolveDescription(agentDsl, config))
                .saver(getSaver(agentDsl.getSaverType()))
                .hooks(buildHooks(agentDsl))
                .llmModel(llmModel)
                .instruction(flowConfig.getInstruction())
                .branches(flowConfig.getBranches())
                .branchAgents(terminalAgents);

        Agent built = builder.build();
        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                .outputKey(null)
                .finalOutputKey(null)
                .build();
    }

    /**
     * 递归判断分支树中是否含有 LLM 语义分支
     */
    private boolean containsLlm(List<FlowConfig.Branch> branches) {
        if (CollectionUtils.isEmpty(branches)) {
            return false;
        }
        for (FlowConfig.Branch branch : branches) {
            if (branch == null) {
                continue;
            }
            if (branch.getMatcher() == FlowConfig.MatcherType.LLM) {
                return true;
            }
            if (!CollectionUtils.isEmpty(branch.getChildren()) && containsLlm(branch.getChildren())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 递归校验分支树并按 agentCode 收集终终结点智能体。
     * 叶子分支必须指定 agentCode；容器分支（含 children）可将自身 agentCode 作为子分支均未命中时的兜底。
     */
    private void collectTerminals(List<FlowConfig.Branch> branches, Set<String> seenCodes,
                                  Map<String, Agent> terminalAgents) {
        for (FlowConfig.Branch branch : branches) {
            if (branch == null) {
                throw ResultCode.INVALID_PARAMS.toException("工作流分支不能为空");
            }
            FlowConfig.MatcherType matcher = branch.getMatcher() == null
                    ? FlowConfig.MatcherType.KEYWORD : branch.getMatcher();
            switch (matcher) {
                case KEYWORD -> {
                    if (CollectionUtils.isEmpty(branch.getKeywords())) {
                        throw ResultCode.INVALID_PARAMS.toException("工作流分支[{}]必须配置命中关键字", describe(branch));
                    }
                }
                case EXPRESSION -> {
                    if (!StringUtils.hasText(branch.getExpression())) {
                        throw ResultCode.INVALID_PARAMS.toException("工作流分支[{}]必须配置表达式", describe(branch));
                    }
                }
                case LLM -> {
                    // capability 可选，缺省时回退子智能体自身描述
                }
            }
            boolean hasChildren = !CollectionUtils.isEmpty(branch.getChildren());
            if (hasChildren) {
                collectTerminals(branch.getChildren(), seenCodes, terminalAgents);
                if (StringUtils.hasText(branch.getAgentCode())) {
                    addTerminal(branch.getAgentCode(), seenCodes, terminalAgents);
                }
            } else {
                if (!StringUtils.hasText(branch.getAgentCode())) {
                    throw ResultCode.INVALID_PARAMS.toException("工作流分支[{}]必须指定Agent或子分支", describe(branch));
                }
                addTerminal(branch.getAgentCode(), seenCodes, terminalAgents);
            }
        }
    }

    private void addTerminal(String code, Set<String> seenCodes, Map<String, Agent> terminalAgents) {
        if (!seenCodes.add(code)) {
            throw ResultCode.INVALID_PARAMS.toException("工作流分支Agent[{}]重复", code);
        }
        terminalAgents.put(code, defaultAgentLoader.loadAgentDTO(code).getAgent());
    }

    private String describe(FlowConfig.Branch branch) {
        return StringUtils.hasText(branch.getAgentCode()) ? branch.getAgentCode()
                : (branch.getMatcher() == null ? "KEYWORD" : branch.getMatcher().name());
    }
}
