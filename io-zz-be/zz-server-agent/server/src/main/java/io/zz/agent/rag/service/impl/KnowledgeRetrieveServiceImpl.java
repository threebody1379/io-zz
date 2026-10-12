package io.zz.agent.rag.service.impl;

import io.zz.agent.model.entity.Model;
import io.zz.agent.model.service.ModelSelector;
import io.zz.agent.rag.datasource.DataSourceProvider;
import io.zz.agent.rag.datasource.DataSourceService;
import io.zz.agent.rag.service.KnowledgeCollectionService;
import io.zz.agent.rag.service.KnowledgeDataSourceService;
import io.zz.agent.rag.service.KnowledgeRetrieveService;
import io.zz.agent.rag.service.KnowledgeService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * {@link KnowledgeRetrieveService} 默认实现：基于 {@link DataSourceService} 解析的向量库连接
 * 与 {@link ModelSelector} 构建的嵌入模型，在真实 {@link VectorStore} 上执行召回。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeRetrieveServiceImpl implements KnowledgeRetrieveService {

    private final KnowledgeService knowledgeService;
    private final DataSourceService dataSourceService;
    private final ModelSelector modelSelector;

    /**
     * 嵌入模型缓存：key = credentialCode#modelCode#dimension。
     * 单例服务内共享，避免每次检索重复构建模型客户端。
     */
    private final Map<String, EmbeddingModel> embeddingModelCache = new ConcurrentHashMap<>();

    @Override
    public List<RetrieveResult> retrieve(RetrieveRequest request) {
        if (request == null || !StringUtils.hasText(request.getQuery())
                || CollectionUtils.isEmpty(request.getCollections())) {
            return List.of();
        }
        DataSourceProvider provider = dataSourceService.getProvider(request.getDataSourceCode());
        List<RetrieveResult> results = new ArrayList<>(request.getCollections().size());
        for (RetrieveCollection collection : request.getCollections()) {
            RetrieveResult result = new RetrieveResult();
            result.setCollectionName(collection.getCollectionName());
            result.setCollectionDistance(collection.getDistance());
            result.setHits(new ArrayList<>());
            try {
                result.setHits(search(provider, request, collection));
            } catch (Exception e) {
                result.setError(e.getMessage());
                log.warn("知识库召回失败：datasource={}, collection={}, query={}, error={}",
                        request.getDataSourceCode(), collection.getCollectionName(), request.getQuery(), e.getMessage());
            }
            results.add(result);
        }
        return results;
    }

    @Override
    public String retrieveContext(RetrieveRequest request) {
        return joinContext(retrieve(request));
    }

    @Override
    public String retrieveContext(List<RetrieveRequest> requests) {
        if (CollectionUtils.isEmpty(requests)) {
            return "";
        }
        Set<String> chunks = new LinkedHashSet<>();
        for (RetrieveRequest request : requests) {
            try {
                KnowledgeRetrieveService.collectTexts(retrieve(request), chunks);
            } catch (Exception e) {
                log.warn("知识库召回跳过：datasource={}, error={}", request.getDataSourceCode(), e.getMessage());
            }
        }
        return String.join(System.lineSeparator() + System.lineSeparator(), chunks);
    }

    @Override
    public List<RetrieveResult> retrieveByKnowledge(KnowledgeRetrieveReq request) {
        if (request == null || request.getKnowledgeId() == null || !StringUtils.hasText(request.getQuery())) {
            return List.of();
        }
        KnowledgeService.KnowledgeDTO knowledge = knowledgeService.list(KnowledgeService.ListReq.builder()
                        .id(request.getKnowledgeId())
                        .needDatasource(true)
                        .needCollections(true)
                        .needDocuments(true)
                        .build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("知识库不存在[%s]", request.getKnowledgeId()));

        KnowledgeDataSourceService.KnowledgeDataSourceDTO dataSource = knowledge.getDatasource();
        Zssert.checkNonNull(dataSource, "知识库未关联向量数据源");
        Zssert.checkStringNotEmpty(dataSource.getCode(), "向量数据源编码为空");
        Zssert.checkStringNotEmpty(knowledge.getCredentialCode(), "知识库未配置向量模型凭证");

        // 目标 Collection：指定则只查该 Collection，否则查该知识库下全部启用 Collection
        List<KnowledgeCollectionService.KnowledgeCollectionDTO> collections =
                Optional.ofNullable(knowledge.getCollections()).orElse(List.of()).stream()
                        .filter(collection -> collection.getStatus() == EnableEnum.ENABLE)
                        .filter(collection -> request.getCollectionId() == null
                                || collection.getId().equals(request.getCollectionId()))
                        .toList();
        Zssert.check(!collections.isEmpty(), ResultCode.INVALID_PARAMS, "未找到可检索的 Collection");

        int topK = request.getTopK() != null ? request.getTopK() : DEFAULT_TOP_K;
        RetrieveRequest retrieveRequest = RetrieveRequest.builder()
                .dataSourceCode(dataSource.getCode())
                .credentialCode(knowledge.getCredentialCode())
                .modelCode(knowledge.getModelCode())
                .query(request.getQuery())
                .collections(collections.stream()
                        .map(collection -> RetrieveCollection.builder()
                                .collectionName(collection.getName())
                                .embeddingDim(collection.getEmbeddingDim())
                                .topK(topK)
                                .similarityThreshold(request.getSimilarityThreshold())
                                .documentIds(resolveDocumentIds(request, knowledge, collection))
                                .distance(collection.getDistance() == null ? null : collection.getDistance().name())
                                .build())
                        .toList())
                .build();
        return retrieve(retrieveRequest);
    }

    /**
     * 在指定 Collection 上执行一次向量检索。
     */
    private List<Hit> search(DataSourceProvider provider, RetrieveRequest request, RetrieveCollection collection) {
        EmbeddingModel embeddingModel = resolveEmbeddingModel(request, collection);
        VectorStore vectorStore = provider.getVectorStore(embeddingModel, collection.getCollectionName());

        SearchRequest.Builder search = SearchRequest.builder()
                .query(request.getQuery())
                .topK(collection.getTopK() == null ? DEFAULT_TOP_K : collection.getTopK());
        if (collection.getSimilarityThreshold() != null) {
            search.similarityThreshold(collection.getSimilarityThreshold().doubleValue());
        }
        // 仅检索指定文档的切片：documentId 与写入向量时的 metadata 对齐（字符串）
        if (!CollectionUtils.isEmpty(collection.getDocumentIds())) {
            List<Object> docIdValues = collection.getDocumentIds().stream()
                    .map(docId -> (Object) docId)
                    .collect(Collectors.toList());
            search.filterExpression(new FilterExpressionBuilder().in(DOCUMENT_ID_KEY, docIdValues).build());
        }

        List<Document> documents = vectorStore.similaritySearch(search.build());
        if (CollectionUtils.isEmpty(documents)) {
            return List.of();
        }
        List<Hit> hits = new ArrayList<>(documents.size());
        for (Document document : documents) {
            Hit hit = new Hit();
            hit.setId(document.getId());
            hit.setScore(document.getScore());
            hit.setText(document.getText());
            hit.setMetadata(document.getMetadata());
            hits.add(hit);
        }
        log.info("知识库召回命中：datasource={}, collection={}, 命中 {} 条",
                request.getDataSourceCode(), collection.getCollectionName(), hits.size());
        return hits;
    }

    /**
     * 按凭证/模型构建嵌入模型并缓存复用；透传 Collection 维度以支持降维。
     */
    private EmbeddingModel resolveEmbeddingModel(RetrieveRequest request, RetrieveCollection collection) {
        String cacheKey = request.getCredentialCode() + "#" + request.getModelCode() + "#" + collection.getEmbeddingDim();
        EmbeddingModel cached = embeddingModelCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        EmbeddingModel embeddingModel = modelSelector.getEmbeddingModelByCode(ModelSelector.GetModelReq.builder()
                        .credentialCode(request.getCredentialCode())
                        .modelCode(request.getModelCode())
                        .modelType(Model.Type.EMBEDDING)
                        .dimensions(collection.getEmbeddingDim())
                        .build())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                        "凭证[%s]下未找到可用向量模型", request.getCredentialCode()));
        embeddingModelCache.put(cacheKey, embeddingModel);
        return embeddingModel;
    }

    /**
     * 解析本次召回的 documentId 过滤条件：
     * <ul>
     *     <li>显式传入 {@code documentIds} 时直接使用（便于手动验证 metadata 过滤）；</li>
     *     <li>否则当 {@code onlyEnabledDocuments=true} 时，复刻生产的"仅启用文档"过滤逻辑；</li>
     *     <li>否则不过滤，对整库做原始召回（默认）。</li>
     * </ul>
     */
    private List<String> resolveDocumentIds(KnowledgeRetrieveReq request, KnowledgeService.KnowledgeDTO knowledge,
                                            KnowledgeCollectionService.KnowledgeCollectionDTO collection) {
        if (!CollectionUtils.isEmpty(request.getDocumentIds())) {
            return request.getDocumentIds();
        }
        if (Boolean.TRUE.equals(request.getOnlyEnabledDocuments())) {
            return Optional.ofNullable(knowledge.getDocuments()).orElse(List.of()).stream()
                    .filter(doc -> collection.getId().equals(doc.getKnowledgeCollectionId()))
                    .filter(doc -> doc.getStatus() == EnableEnum.ENABLE)
                    .map(doc -> String.valueOf(doc.getId()))
                    .toList();
        }
        return List.of();
    }

}
