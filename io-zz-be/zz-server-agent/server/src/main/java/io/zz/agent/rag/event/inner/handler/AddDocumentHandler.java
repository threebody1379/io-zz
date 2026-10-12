package io.zz.agent.rag.event.inner.handler;

import io.zz.agent.model.entity.Model;
import io.zz.agent.model.service.ModelSelector;
import io.zz.agent.rag.dao.KnowledgeCollectionMapper;
import io.zz.agent.rag.dao.KnowledgeDataSourceMapper;
import io.zz.agent.rag.dao.KnowledgeDocumentMapper;
import io.zz.agent.rag.dao.KnowledgeMapper;
import io.zz.agent.rag.datasource.DataSourceProvider;
import io.zz.agent.rag.datasource.DataSourceService;
import io.zz.agent.rag.entity.Knowledge;
import io.zz.agent.rag.entity.KnowledgeCollection;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.agent.rag.entity.KnowledgeDocument;
import io.zz.agent.rag.event.inner.RagEventCode;
import io.zz.agent.rag.event.inner.payload.KnowledgeDocumentUpsertedPayload;
import io.zz.agent.rag.extraction.ExtractionResult;
import io.zz.agent.rag.extraction.ExtractionService;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import io.zz.agent.rag.service.KnowledgeDocumentService;
import io.zz.agent.rag.service.RagBeanConverter;
import io.zz.infra.oss.api.OssApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 文档入库处理器：消费 {@link RagEventCode#KNOWLEDGE_DOCUMENT_UPSERTED} 事件，
 * 对新建的「待处理（PENDING）」文档执行：下载文件 → 解析正文（Tika/Docling）→ 分片 → 向量化写入 Collection，
 * 期间将处理状态在 {@code PENDING → PROCESSING → PROCESSED / FAILED} 间流转。
 * <p>
 * 向量化所需的 {@link EmbeddingModel} 按所属知识库配置的凭证/模型动态构建；
 * 未配置向量模型时仅完成解析与切片，不写向量。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AddDocumentHandler {

    private final EventConsumer eventConsumer;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeCollectionMapper collectionMapper;
    private final KnowledgeDataSourceMapper dataSourceMapper;
    private final KnowledgeMapper knowledgeMapper;
    private final DataSourceService dataSourceService;
    private final OssApi ossApi;
    private final ExtractionService extractionService;
    /** Bean 转换器：重新解析后把实体转成对外 DTO */
    private final RagBeanConverter beanConverter;
    /** 向量模型选择器：按知识库配置的凭证/模型动态构建 EmbeddingModel */
    private final ModelSelector modelSelector;

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(RagEventCode.KNOWLEDGE_DOCUMENT_UPSERTED,
                this::onKnowledgeDocumentUpserted, "onEvent@AddDocumentHandler");
    }

    public void onKnowledgeDocumentUpserted(Event event, EventConsumer.Context context) {
        KnowledgeDocumentUpsertedPayload payload = event.normalize(KnowledgeDocumentUpsertedPayload.class);
        KnowledgeDocumentService.KnowledgeDocumentDTO doc = payload.getNewValue();
        if (doc == null || doc.getId() == null) {
            return;
        }
        // 仅处理「新建」且处于「待处理」的文档；更新事件不重复触发解析
        if (payload.getOldValue() != null) {
            return;
        }
        if (doc.getProcessingStatus() != null && doc.getProcessingStatus() != KnowledgeDocument.ProcessingStatus.PENDING) {
            return;
        }
        try {
            process(doc.getId());
        } catch (Exception e) {
            log.error("文档入库处理异常 docId={}", doc.getId(), e);
        }
    }

    @Transactional(rollbackFor = Throwable.class)
    public void process(Long docId) {
        KnowledgeDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            return;
        }
        if (doc.getProcessingStatus() != null && doc.getProcessingStatus() != KnowledgeDocument.ProcessingStatus.PENDING) {
            return;
        }
        // 进入处理中
        doc.setProcessingStatus(KnowledgeDocument.ProcessingStatus.PROCESSING);
        documentMapper.updateById(doc);

        try {
            // 1) 下载文档字节
            byte[] bytes = ossApi.download(doc.getFileUrl());
            // 2) 解析（纯文本 + 结构化块）并按文档配置的策略分片
            ExtractionResult extraction = extractionService.extract(
                    new ByteArrayInputStream(bytes), doc.getTitle(),
                    doc.getParserType(), doc.getParseConfig(),
                    doc.getChunkStrategy(), doc.getChunkConfig());
            String text = extraction.getDocument().getText();
            doc.setRawContent(text);
            // 3) 切片
            List<TextChunk> chunks = extraction.getChunks();
            log.info("文档解析完成 docId={} 解析器={} 策略={} 字符数={} 切片数={}",
                    docId, extraction.getDocument().getParserType(),
                    extraction.getOptions().getStrategy(), text.length(), chunks.size());
            // 4) 向量化并写入 Collection
            ingest(doc, chunks);
            // 处理完成
            doc.setProcessingStatus(KnowledgeDocument.ProcessingStatus.PROCESSED);
        } catch (Exception e) {
            log.error("文档处理失败 docId={}", docId, e);
            doc.setProcessingStatus(KnowledgeDocument.ProcessingStatus.FAILED);
        }
        documentMapper.updateById(doc);
    }

    /**
     * 重新解析文档：校验后把状态重置为「待处理」，再走一次 {@link #process(Long)} 全流程
     * （下载 → 解析 → 切片 → 向量化写入 Collection），用于失败的文档修复后重试。
     *
     * @param docId 文档 ID
     * @return 重新解析后的文档（含最终处理状态 PROCESSED / FAILED）
     */
    @Transactional(rollbackFor = Throwable.class)
    public KnowledgeDocumentService.KnowledgeDocumentDTO reprocess(Long docId) {
        Zssert.checkNonNull(docId, "ID不能为空");
        KnowledgeDocument doc = documentMapper.selectById(docId);
        Zssert.checkNonNull(doc, ResultCode.ENTITY_NOT_FOUND, "文档不存在");
        // 仅失败的文档可重新解析：避免重复入库造成向量重复写入
        Zssert.check(doc.getProcessingStatus() == KnowledgeDocument.ProcessingStatus.FAILED,
                ResultCode.INVALID_PARAMS, "仅处理失败的文档可重新解析");

        // 重置为待处理，否则 process 会因状态非 PENDING 直接跳过
        doc.setProcessingStatus(KnowledgeDocument.ProcessingStatus.PENDING);
        documentMapper.updateById(doc);
        log.info("文档重新解析开始 docId={}", docId);
        process(docId);
        return beanConverter.fromKnowledgeDocument(documentMapper.selectById(docId));
    }

    /**
     * 将切片向量化并写入所属 Collection。
     * <p>
     * 向量模型取自所属知识库（{@link Knowledge#credentialCode} / {@link Knowledge#modelCode}）配置的嵌入模型，
     * 由 {@link ModelSelector#getEmbeddingModelByCode} 动态构建；无 Collection、无数据源或未找到可用向量模型时，
     * 仅完成解析与切片，不写向量。
     */
    private void ingest(KnowledgeDocument doc, List<TextChunk> chunks) {
        if (doc.getKnowledgeCollectionId() == null) {
            log.warn("文档 {} 未关联 Collection，跳过向量写入（仅完成解析）", doc.getId());
            return;
        }
        KnowledgeCollection collection = collectionMapper.selectById(doc.getKnowledgeCollectionId());
        if (collection == null) {
            log.warn("文档 {} 关联的 Collection[{}] 不存在，跳过向量写入", doc.getId(), doc.getKnowledgeCollectionId());
            return;
        }
        KnowledgeDataSource dataSource = dataSourceMapper.selectById(collection.getKnowledgeDataSourceId());
        if (dataSource == null) {
            log.warn("Collection[{}] 未关联向量数据源，跳过向量写入", collection.getId());
            return;
        }
        // 按知识库配置的凭证/模型构建 EmbeddingModel
        Knowledge knowledge = knowledgeMapper.selectById(doc.getKnowledgeId());
        if (knowledge == null || !StringUtils.hasText(knowledge.getCredentialCode())) {
            log.warn("文档 {} 所属知识库未配置向量模型凭证，跳过向量写入", doc.getId());
            return;
        }
        Optional<EmbeddingModel> embeddingModel = modelSelector.getEmbeddingModelByCode(ModelSelector.GetModelReq.builder()
                .credentialCode(knowledge.getCredentialCode())
                .modelCode(knowledge.getModelCode())
                .modelType(Model.Type.EMBEDDING)
                // 把集合的目标维度透传给向量模型，使其输出与集合维度一致（支持降维）；
                // 火山多模态 / OpenAI text-embedding-3 等会在请求体带 dimensions，不匹配时用集合维度重建
                .dimensions(collection.getEmbeddingDim())
                .build());
        if (embeddingModel.isEmpty()) {
            log.warn("知识库 {} 凭证 {} 下未找到可用的向量模型，文档 {} 跳过向量写入",
                    knowledge.getId(), knowledge.getCredentialCode(), doc.getId());
            return;
        }
        DataSourceProvider provider = dataSourceService.getProvider(dataSource.getCode());
        VectorStore vectorStore = provider.getVectorStore(embeddingModel.get(), collection.getName());
        List<Document> aiDocs = chunks.stream()
                .map(chunk -> {
                    // 基础溯源元数据 + 分片元数据（标题路径 / 页码 / 块类型）；
                    // 统一转成字符串，兼容向量库 payload 标量类型
                    Map<String, Object> metadata = new HashMap<>();
                    metadata.put("documentId", String.valueOf(doc.getId()));
                    metadata.put("knowledgeId", String.valueOf(doc.getKnowledgeId()));
                    metadata.put("collectionId", String.valueOf(collection.getId()));
                    metadata.put("chunkIndex", String.valueOf(chunk.getIndex()));
                    chunk.getMetadata().forEach((key, value) -> metadata.put(key, String.valueOf(value)));
                    return Document.builder()
                            .text(chunk.getText())
                            .metadata(metadata)
                            .build();
                })
                .toList();
        vectorStore.add(aiDocs);
        log.info("文档 {} 向量写入完成，共 {} 片，collection={}", doc.getId(), aiDocs.size(), collection.getName());
    }
}
