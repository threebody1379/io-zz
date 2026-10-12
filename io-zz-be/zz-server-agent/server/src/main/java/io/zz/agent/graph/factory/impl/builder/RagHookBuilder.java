package io.zz.agent.graph.factory.impl.builder;

import io.zz.agent.agent.entity.AgentKnowledge;
import io.zz.agent.graph.factory.impl.hook.KnowledgeRagSpec;
import io.zz.agent.graph.factory.impl.hook.RAGAgentHook;
import io.zz.agent.agent.service.AgentKnowledgeService;
import io.zz.agent.rag.service.KnowledgeDataSourceService;
import io.zz.agent.rag.service.KnowledgeDocumentService;
import io.zz.agent.rag.service.KnowledgeRetrieveService;
import io.zz.agent.rag.service.KnowledgeService;
import io.zz.support.common.enums.EnableEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 智能体知识库装配：把 {@link AgentKnowledgeService.AgentKnowledgeDTO}（智能体-知识库关联）
 * 解析成 {@link RAGAgentHook} 所需的检索规格 {@link KnowledgeRagSpec}，并构建两步 RAG 的 AgentHook。
 * <p>
 * 只查询一次：用一次 {@link KnowledgeService#list} 装配出知识库及其
 * datasource / collection / document（{@code needDatasource + needCollections + needDocuments}），
 * 后两者直接取自装配结果，不再单独查数据源与 Collection。
 * <p>
 * 规则：
 * <ul>
 *     <li>遍历智能体绑定的知识库，取其已装配的向量数据源与名下启用的 Collection；</li>
 *     <li>一个知识库下可挂多个 Collection，全部纳入同一 {@link KnowledgeRagSpec}，检索时逐个查询后合并；</li>
 *     <li>检索参数（topK / 相似度阈值）取自绑定关系 {@link AgentKnowledge}（绑定时设置），
 *     该知识库下所有 Collection 共用；为空则由召回服务取默认值；</li>
 *     <li>检索仅命中「启用文档」的切片：按 Collection 聚合状态为 {@code ENABLE} 的文档 id，
 *     作为 {@code documentId in (...)} 过滤条件（与写入向量时的 metadata 对齐），禁用文档不进入 RAG；</li>
 *     <li>单个知识库装配失败（未配凭证、无数据源、无启用 Collection / 文档等）只告警跳过，不阻断智能体加载；</li>
 *     <li>未绑定任何知识库（或全部不可用）时返回空，不装配 Hook。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RagHookBuilder {

    /**
     * 关联数据批量查询上限，避免知识库/Collection 较多时被默认 limit 截断。
     */
    private static final int QUERY_LIMIT = 10000;

    private final KnowledgeService knowledgeService;
    private final KnowledgeRetrieveService knowledgeRetrieveService;

    /**
     * 构建两步 RAG 的 {@link RAGAgentHook}。
     *
     * @param knowledges 智能体绑定的知识库关联（{@code AgentDslDTO.knowledges}）
     * @param agentCode  智能体编码，用于 Hook 命名与日志定位
     * @return 绑定知识库且存在可用 Collection 时返回 Hook；否则返回空
     */
    public Optional<RAGAgentHook> buildHooks(List<AgentKnowledgeService.AgentKnowledgeDTO> knowledges, String agentCode) {
        List<KnowledgeRagSpec> specs = resolveSpecs(knowledges, agentCode);
        if (specs.isEmpty()) {
            return Optional.empty();
        }
        int collectionCount = specs.stream().mapToInt(spec -> spec.getCollections().size()).sum();
        log.info("Agent[{}] 装配 RAG Hook：知识库 {} 个，Collection {} 个", agentCode, specs.size(), collectionCount);
        return Optional.of(new RAGAgentHook(agentCode, specs, knowledgeRetrieveService));
    }

    /**
     * 解析智能体绑定的知识库检索规格，供 graph 侧 hook 与 harness 侧 RAG 服务复用。
     * <p>
     * 单个知识库装配失败（未配凭证、无数据源、无启用 Collection / 文档等）只告警跳过。
     *
     * @return 可用的检索规格列表；全部不可用时返回空列表
     */
    public List<KnowledgeRagSpec> resolveSpecs(List<AgentKnowledgeService.AgentKnowledgeDTO> knowledges,
                                                String agentCode) {
        if (CollectionUtils.isEmpty(knowledges)) {
            return List.of();
        }
        // 绑定关系即检索策略来源：topK / 相似度阈值取自 agent_knowledge（绑定时设置）
        Map<Long, AgentKnowledgeService.AgentKnowledgeDTO> bindingByKnowledgeId = knowledges.stream()
                .filter(binding -> binding.getKnowledgeId() != null)
                .collect(Collectors.toMap(AgentKnowledge::getKnowledgeId, Function.identity(), (a, b) -> a));
        Set<Long> knowledgeIds = bindingByKnowledgeId.keySet();
        if (knowledgeIds.isEmpty()) {
            return List.of();
        }

        // 一次查询装配知识库详情：数据源 + Collection + 文档
        List<KnowledgeService.KnowledgeDTO> knowledgeList = knowledgeService.list(KnowledgeService.ListReq.builder()
                .ids(knowledgeIds)
                .status(EnableEnum.ENABLE)
                .needDatasource(true)
                .needCollections(true)
                .needDocuments(true)
                .limitSize(QUERY_LIMIT)
                .build());
        if (CollectionUtils.isEmpty(knowledgeList)) {
            log.warn("Agent[{}] 绑定的知识库均不可用，跳过 RAG：{}", agentCode, knowledgeIds);
            return List.of();
        }

        List<KnowledgeRagSpec> specs = new ArrayList<>();
        for (KnowledgeService.KnowledgeDTO knowledge : knowledgeList) {
            AgentKnowledgeService.AgentKnowledgeDTO binding = bindingByKnowledgeId.get(knowledge.getId());
            if (binding == null) {
                log.warn("知识库[{}]无绑定关系，跳过 RAG 关联", knowledge.getId());
                continue;
            }
            if (!StringUtils.hasText(knowledge.getCredentialCode())) {
                log.warn("知识库[{}]未配置向量模型凭证，跳过 RAG 关联", knowledge.getId());
                continue;
            }
            KnowledgeDataSourceService.KnowledgeDataSourceDTO dataSource = knowledge.getDatasource();
            if (dataSource == null || !StringUtils.hasText(dataSource.getCode())) {
                log.warn("知识库[{}]未关联可用向量数据源，跳过 RAG 关联", knowledge.getId());
                continue;
            }
            List<KnowledgeDocumentService.KnowledgeDocumentDTO> documents =
                    Optional.ofNullable(knowledge.getDocuments()).orElse(List.of());
            List<KnowledgeRagSpec.CollectionRagSpec> collectionSpecs = Optional.ofNullable(knowledge.getCollections())
                    .orElse(List.of()).stream()
                    .filter(collection -> collection.getStatus() == EnableEnum.ENABLE)
                    .map(collection -> {
                        List<KnowledgeDocumentService.KnowledgeDocumentDTO> docsForCollection = documents.stream()
                                .filter(doc -> collection.getId().equals(doc.getKnowledgeCollectionId()))
                                .toList();
                        // 该 Collection 下已无任何文档记录时不过滤（兜底，避免误伤历史数据）
                        if (docsForCollection.isEmpty()) {
                            return KnowledgeRagSpec.CollectionRagSpec.builder()
                                    .collectionId(collection.getId())
                                    .collectionName(collection.getName())
                                    .topK(binding.getTopK())
                                    .embeddingDim(collection.getEmbeddingDim())
                                    .similarityThreshold(binding.getSimilarityThreshold())
                                    .build();
                        }
                        // 仅保留启用的文档：禁用文档的切片不应进入 RAG 检索
                        List<KnowledgeDocumentService.KnowledgeDocumentDTO> enabledDocs = docsForCollection.stream()
                                .filter(doc -> doc.getStatus() == EnableEnum.ENABLE)
                                .toList();
                        if (enabledDocs.isEmpty()) {
                            log.warn("知识库[{}] Collection[{}] 下已无启用文档，跳过检索",
                                    knowledge.getId(), collection.getName());
                            return null;
                        }
                        List<String> enabledDocIds = enabledDocs.stream()
                                .map(doc -> String.valueOf(doc.getId()))
                                .toList();
                        // 标题随检索规格一并装配：命中后回填引用，无需回查文档表
                        Map<String, String> docTitles = enabledDocs.stream()
                                .collect(Collectors.toMap(doc -> String.valueOf(doc.getId()),
                                        doc -> Optional.ofNullable(doc.getTitle()).orElse(""), (a, b) -> a));
                        return KnowledgeRagSpec.CollectionRagSpec.builder()
                                .collectionId(collection.getId())
                                .collectionName(collection.getName())
                                .topK(binding.getTopK())
                                .embeddingDim(collection.getEmbeddingDim())
                                .similarityThreshold(binding.getSimilarityThreshold())
                                .documentIds(enabledDocIds)
                                .documentTitles(docTitles)
                                .build();
                    })
                    .filter(Objects::nonNull)
                    .toList();
            if (collectionSpecs.isEmpty()) {
                log.warn("知识库[{}]下无启用的 Collection，跳过 RAG 关联", knowledge.getId());
                continue;
            }
            specs.add(KnowledgeRagSpec.builder()
                    .knowledgeId(knowledge.getId())
                    .knowledgeName(knowledge.getName())
                    .dataSourceCode(dataSource.getCode())
                    .credentialCode(knowledge.getCredentialCode())
                    .modelCode(knowledge.getModelCode())
                    .collections(collectionSpecs)
                    .build());
        }
        return specs;
    }
}
