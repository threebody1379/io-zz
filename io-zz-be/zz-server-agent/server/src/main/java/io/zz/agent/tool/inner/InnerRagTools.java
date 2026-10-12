package io.zz.agent.tool.inner;

import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.agent.service.AgentKnowledgeService;
import io.zz.agent.rag.service.KnowledgeRetrieveService;
import io.zz.agent.rag.service.KnowledgeService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 内置知识库工具：供智能体在运行时自主感知「我能用哪些知识库」并按需召回。
 * <p>
 * 与两步 RAG（{@code RAGAgentHook}）的区别：Hook 在 Agent 启动前用用户首句一次性检索并注入 SystemMessage；
 * 本工具把检索时机交给模型——模型先 {@link #listKnowledge} 看清可用知识库，
 * 再用 {@link #retrieve} 按当前推理需要的关键字自主召回。
 * <p>
 * 检索本身（数据源解析、嵌入模型、Collection 定位、启用文档过滤）不在此重复实现，
 * 统一走 {@link KnowledgeRetrieveService#retrieveByKnowledge}；
 * 召回参数（topK / 相似度阈值）沿用绑定关系 {@code agent_knowledge} 上的「使用方策略」。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InnerRagTools {
    /**
     * 关联数据批量查询上限，避免知识库较多时被默认 limit 截断。
     */
    private static final int QUERY_LIMIT = 200;

    private final KnowledgeService knowledgeService;
    private final KnowledgeRetrieveService knowledgeRetrieveService;
    private final AgentKnowledgeService agentKnowledgeService;
    private final AgentDslService agentDslService;

    /**
     * 列出当前 agent 可用的知识库。
     */
    @Tool(description = "获取当前agent可以使用的知识库列表，返回知识库编码(code)、名称与简介；"
            + "先用本方法确认可用知识库，再用 retrieve 按关键字召回")
    public List<KnowledgeService.KnowledgeDTO> listKnowledge(@ToolParam(required = true,
            description = "agentCode") String agentCode) {

        List<AgentKnowledgeService.AgentKnowledgeDTO> bindings = listBindings(agentCode, null);
        Set<Long> knowledgeIds = bindings.stream()
                .map(AgentKnowledgeService.AgentKnowledgeDTO::getKnowledgeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (knowledgeIds.isEmpty()) {
            return List.of();
        }
        // 与 RAG 检索口径一致：只暴露启用状态的知识库
        return knowledgeService.list(KnowledgeService.ListReq.builder()
                .ids(knowledgeIds)
                .status(EnableEnum.ENABLE)
                .limitSize(QUERY_LIMIT)
                .build());
    }

    /**
     * 按关键字在 agent 可用的知识库中召回。
     */
    @Tool(description = "通过关键字在当前agent可用的知识库中召回相关内容，返回命中的知识片段文本；无命中时返回空字符串")
    public String retrieve(@ToolParam(required = true,
            description = "agentCode") String agentCode,
                           @ToolParam(required = true,
                                   description = "召回关键字：一句话或若干关键词，会向量化后在知识库中做相似度检索") String query,
                           @ToolParam(required = false,
                                   description = "知识库编码，取自 listKnowledge 返回的 code；为空则在该 agent 绑定的全部知识库中召回") String knowledgeCode,
                           @ToolParam(required = false,
                                   description = "召回条数上限；为空时取绑定关系上的配置，仍未配置则取默认值") Integer topK) {

        if (!StringUtils.hasText(query)) {
            return "";
        }
        List<AgentKnowledgeService.AgentKnowledgeDTO> bindings = listBindings(agentCode, knowledgeCode);
        if (bindings.isEmpty()) {
            return "";
        }
        List<KnowledgeRetrieveService.RetrieveResult> results = new ArrayList<>();
        for (AgentKnowledgeService.AgentKnowledgeDTO binding : bindings) {
            try {
                results.addAll(knowledgeRetrieveService.retrieveByKnowledge(
                        KnowledgeRetrieveService.KnowledgeRetrieveReq.builder()
                                .knowledgeId(binding.getKnowledgeId())
                                .query(query)
                                .topK(topK != null ? topK : binding.getTopK())
                                .similarityThreshold(binding.getSimilarityThreshold())
                                // 与生产 RAG 口径一致：禁用文档的切片不参与召回
                                .onlyEnabledDocuments(true)
                                .build()));
            } catch (Exception e) {
                // 单个知识库不可用（数据源不通 / 凭证失效）只告警跳过，不阻断其余知识库
                log.warn("知识库召回跳过：agent={}, knowledge={}, error={}",
                        agentCode, binding.getKnowledgeId(), e.getMessage());
            }
        }
        Set<String> chunks = new LinkedHashSet<>();
        KnowledgeRetrieveService.collectTexts(results, chunks);
        log.info("知识库工具召回完成：agent={}, 知识库 {} 个，命中 {} 段", agentCode, bindings.size(), chunks.size());
        return String.join(System.lineSeparator() + System.lineSeparator(), chunks);
    }

    /**
     * 取 agent 与知识库的绑定关系（即检索策略来源）：agentCode 解析出 agent 后再查其挂载的知识库，
     * 指定 {@code knowledgeCode} 时只取该知识库的绑定。
     */
    private List<AgentKnowledgeService.AgentKnowledgeDTO> listBindings(String agentCode, String knowledgeCode) {
        AgentDslService.AgentDslDTO agent = agentDslService.getByCode(agentCode)
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("Agent不存在[%s]", agentCode));
        List<AgentKnowledgeService.AgentKnowledgeDTO> bindings = agentKnowledgeService.list(
                AgentKnowledgeService.ListReq.builder()
                        .agentId(agent.getId())
                        .knowledgeCode(StringUtils.hasText(knowledgeCode) ? knowledgeCode : null)
                        .limitSize(QUERY_LIMIT)
                        .build());
        return CollectionUtils.isEmpty(bindings) ? List.of() : bindings;
    }
}
