package io.zz.agent.graph.factory.impl.hook;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.hook.AgentHook;
import com.alibaba.cloud.ai.graph.agent.hook.HookPosition;
import com.alibaba.cloud.ai.graph.agent.hook.HookPositions;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import io.zz.agent.agent.message.data.ReferenceContent;
import io.zz.agent.rag.service.KnowledgeRetrieveService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 两步 RAG（Two-Step RAG）的 {@link AgentHook} 实现：在 Agent 启动前（{@link HookPosition#BEFORE_AGENT}）
 * 只检索一次，把检索到的知识库上下文写入 {@link RunnableConfig#metadata()}，
 * 再由本 Hook 提供的 {@link RAGModelInterceptor} 在每次模型调用前把上下文注入 SystemMessage。
 * <p>
 * 检索永远发生在生成之前，流程简单可预测；因查询在 Agent 启动时确定，故只在 Agent 生命周期内检索一次，
 * 避免 reasoning 每轮重复检索带来的开销。
 * <p>
 * 一个智能体可绑定多个知识库，且一个知识库下可挂多个 Collection（{@link KnowledgeRagSpec#getCollections()}）；
 * 具体的向量检索（数据源解析、嵌入模型、Collection 查询、过滤条件）统一委托给
 * {@link KnowledgeRetrieveService}，本 Hook 只负责把 {@link KnowledgeRagSpec} 映射成召回请求。
 * <p>
 * 除上下文外，召回命中的「知识库 + 其中命中的文档（documentId）」会写入对话侧经
 * {@link RunnableConfig#metadata()} 传入的引用收集器（{@link #RAG_REFERENCE_SINK_KEY}，请求作用域），
 * 由对话侧以 {@link ReferenceContent.RagReference} 形式下发给前端展示并随消息落库。
 * 走请求级收集器而非全局暂存：天然按请求隔离，多子 Agent 召回可叠加，且无残留清理负担。
 */
@Slf4j
@HookPositions({HookPosition.BEFORE_AGENT})
public class RAGAgentHook extends AgentHook {

    /**
     * 检索上下文在 {@link RunnableConfig#metadata()} / {@code ModelRequest.context} 中的键。
     */
    public static final String RAG_CONTEXT_KEY = "rag_agent_context";

    /**
     * 引用收集器在 {@link RunnableConfig#metadata()} 中的键：对话侧放入 {@link RagReferenceSink}，
     * Hook 命中后向其写入本轮引用；metadata 不进 checkpoint，收集器仅存在于单次请求内。
     */
    public static final String RAG_REFERENCE_SINK_KEY = "rag_reference_sink";

    /**
     * 一轮召回引用的接收器：由对话入口在构建 {@link RunnableConfig} 时传入，
     * 类型化以避免 metadata 裸 {@code Consumer} 的强转。
     */
    @FunctionalInterface
    public interface RagReferenceSink extends Consumer<List<ReferenceContent.RagReference>> {
    }

    private final String agentCode;

    /**
     * 该智能体绑定的知识库检索规格（一库多 Collection）
     */
    private final List<KnowledgeRagSpec> specs;

    private final KnowledgeRetrieveService knowledgeRetrieveService;

    public RAGAgentHook(String agentCode, List<KnowledgeRagSpec> specs,
                        KnowledgeRetrieveService knowledgeRetrieveService) {
        this.agentCode = agentCode;
        this.specs = specs;
        this.knowledgeRetrieveService = knowledgeRetrieveService;
    }

    @Override
    public String getName() {
        return "rag_agent_hook_" + agentCode;
    }

    @Override
    public CompletableFuture<Map<String, Object>> beforeAgent(OverAllState state, RunnableConfig config) {
        String query = extractQuery(state);
        if (!StringUtils.hasText(query)) {
            return CompletableFuture.completedFuture(Map.of());
        }
        RagOutcome outcome = retrieve(query);
        if (!StringUtils.hasText(outcome.context())) {
            return CompletableFuture.completedFuture(Map.of());
        }
        // 命中引用交给对话侧：随回答下发 SSE 并旁路落库；多个 RAG 子 Agent 时逐批追加
        writeReferences(config, outcome.references());
        // 写入 metadata，AgentLlmNode 会把它作为 ModelRequest.context 透传给模型拦截器
        config.metadata().ifPresent(metadata -> metadata.put(RAG_CONTEXT_KEY, outcome.context()));
        return CompletableFuture.completedFuture(Map.of());
    }

    /**
     * 把本轮命中引用写入对话侧传入的收集器；未传入（非对话入口触发的调用）时直接丢弃。
     */
    private void writeReferences(RunnableConfig config, List<ReferenceContent.RagReference> references) {
        if (CollectionUtils.isEmpty(references)) {
            return;
        }
        config.metadata(RAG_REFERENCE_SINK_KEY)
                .filter(RagReferenceSink.class::isInstance)
                .map(RagReferenceSink.class::cast)
                .ifPresent(sink -> sink.accept(references));
    }

    @Override
    public List<ModelInterceptor> getModelInterceptors() {
        return List.of(new RAGModelInterceptor());
    }

    /**
     * 一次召回的产出：喂模型的上下文 + 供展示的引用来源。
     */
    private record RagOutcome(String context, List<ReferenceContent.RagReference> references) {
    }

    /**
     * 单个知识库的检索规格与其对应的召回请求（引用回填需要回查规格里的知识库与 Collection 信息）。
     */
    private record SpecRequest(KnowledgeRagSpec spec, KnowledgeRetrieveService.RetrieveRequest request) {
    }

    /**
     * 把本 Hook 绑定的知识库规格映射成召回请求，逐个知识库检索后合并上下文与引用。
     * <p>
     * 走 {@link KnowledgeRetrieveService#retrieve} 而非 {@code retrieveContext}：前者保留命中的
     * {@code metadata}（含 documentId），后者只返回合并后的文本——为拿到引用就不能再退化为文本。
     */
    private RagOutcome retrieve(String query) {
        List<SpecRequest> specRequests = specs.stream()
                .filter(spec -> !CollectionUtils.isEmpty(spec.getCollections()))
                .map(spec -> new SpecRequest(spec, KnowledgeRetrieveService.RetrieveRequest.builder()
                        .dataSourceCode(spec.getDataSourceCode())
                        .credentialCode(spec.getCredentialCode())
                        .modelCode(spec.getModelCode())
                        .query(query)
                        .collections(spec.getCollections().stream()
                                .map(collection -> KnowledgeRetrieveService.RetrieveCollection.builder()
                                        .collectionName(collection.getCollectionName())
                                        .embeddingDim(collection.getEmbeddingDim())
                                        .topK(collection.getTopK())
                                        .similarityThreshold(collection.getSimilarityThreshold())
                                        .documentIds(collection.getDocumentIds())
                                        .build())
                                .toList())
                        .build()))
                .toList();
        if (specRequests.isEmpty()) {
            return new RagOutcome("", List.of());
        }
        Set<String> chunks = new LinkedHashSet<>();
        List<ReferenceContent.RagReference> references = new ArrayList<>();
        for (SpecRequest specRequest : specRequests) {
            try {
                List<KnowledgeRetrieveService.RetrieveResult> results =
                        knowledgeRetrieveService.retrieve(specRequest.request());
                KnowledgeRetrieveService.collectTexts(results, chunks);
                buildReference(specRequest.spec(), results).ifPresent(references::add);
            } catch (Exception e) {
                // 单个知识库不可用（数据源不通 / 凭证失效）只告警跳过，不阻断其余知识库的召回
                log.warn("知识库召回跳过：agent={}, knowledge={}, error={}",
                        agentCode, specRequest.spec().getKnowledgeId(), e.getMessage());
            }
        }
        log.info("RAG 检索完成：agent={}, 知识库 {} 个，命中 {} 个", agentCode, specRequests.size(), references.size());
        String context = String.join(System.lineSeparator() + System.lineSeparator(), chunks);
        return new RagOutcome(context, references);
    }

    /**
     * 把一个知识库的召回结果汇总成引用：命中的 documentId 取自切片 metadata，
     * 同一文档的多条切片合并（得分取最佳、切片条数累加）。
     *
     * @return 该知识库无任何有效命中（或全部召回失败）时返回空
     */
    private Optional<ReferenceContent.RagReference> buildReference(KnowledgeRagSpec spec,
                                                 List<KnowledgeRetrieveService.RetrieveResult> results) {
        if (CollectionUtils.isEmpty(results)) {
            return Optional.empty();
        }
        // Collection 名称 → id，用于回填命中文档的所属 Collection
        Map<String, Long> collectionIdByName = Optional.ofNullable(spec.getCollections()).orElse(List.of()).stream()
                .filter(collection -> StringUtils.hasText(collection.getCollectionName()))
                .collect(Collectors.toMap(KnowledgeRagSpec.CollectionRagSpec::getCollectionName,
                        KnowledgeRagSpec.CollectionRagSpec::getCollectionId, (a, b) -> a));
        Map<String, String> titles = Optional.ofNullable(spec.getCollections()).orElse(List.of()).stream()
                .map(KnowledgeRagSpec.CollectionRagSpec::getDocumentTitles)
                .filter(Objects::nonNull)
                .collect(HashMap::new, HashMap::putAll, HashMap::putAll);

        Map<String, ReferenceContent.RagReference.DocumentRef> documents = new LinkedHashMap<>();
        for (KnowledgeRetrieveService.RetrieveResult result : results) {
            if (StringUtils.hasText(result.getError()) || CollectionUtils.isEmpty(result.getHits())) {
                continue;
            }
            for (KnowledgeRetrieveService.Hit hit : result.getHits()) {
                String documentId = hit == null || hit.getMetadata() == null
                        ? null
                        : Objects.toString(hit.getMetadata().get(KnowledgeRetrieveService.DOCUMENT_ID_KEY), null);
                if (!StringUtils.hasText(documentId)) {
                    continue;
                }
                ReferenceContent.RagReference.DocumentRef doc = documents.computeIfAbsent(documentId,
                        id -> ReferenceContent.RagReference.DocumentRef.builder()
                                .documentId(id)
                                .title(Optional.ofNullable(titles.get(id)).filter(StringUtils::hasText).orElse(null))
                                .collectionId(collectionIdByName.get(result.getCollectionName()))
                                .collectionName(result.getCollectionName())
                                .hitCount(0)
                                .build());
                doc.setHitCount(doc.getHitCount() + 1);
                if (hit.getScore() != null && (doc.getScore() == null || hit.getScore() > doc.getScore())) {
                    doc.setScore(hit.getScore());
                }
            }
        }
        if (documents.isEmpty()) {
            return Optional.empty();
        }
        List<ReferenceContent.RagReference.DocumentRef> docs = documents.values().stream()
                .sorted(Comparator.comparing(ReferenceContent.RagReference.DocumentRef::getScore,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return Optional.of(ReferenceContent.RagReference.builder()
                .knowledgeId(spec.getKnowledgeId())
                .knowledgeName(spec.getKnowledgeName())
                .documents(docs)
                .build());
    }

    /**
     * 取检索查询词：优先取会话中最后一条用户消息文本；
     * 子智能体作为节点执行时用户输入可能落在 {@code input} 键，故再兜底读取。
     */
    private String extractQuery(OverAllState state) {
        String fromMessages = state.value("messages")
                .filter(List.class::isInstance)
                .map(List.class::cast)
                .map(this::lastUserMessage)
                .orElse(null);
        if (StringUtils.hasText(fromMessages)) {
            return fromMessages;
        }
        return state.value("input")
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(StringUtils::hasText)
                .orElse(null);
    }

    private String lastUserMessage(List<?> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i) instanceof UserMessage userMessage && StringUtils.hasText(userMessage.getText())) {
                return userMessage.getText();
            }
        }
        return null;
    }
}
