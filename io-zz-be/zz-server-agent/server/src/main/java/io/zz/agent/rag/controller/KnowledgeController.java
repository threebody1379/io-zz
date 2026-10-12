package io.zz.agent.rag.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.rag.entity.Knowledge;
import io.zz.agent.rag.service.KnowledgeRetrieveService;
import io.zz.agent.rag.service.KnowledgeService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识库。
 */
@RestController
@RequestMapping("/rag/knowledge")
@RequiredArgsConstructor
public class KnowledgeController {
    private final KnowledgeService knowledgeService;
    private final KnowledgeRetrieveService knowledgeRetrieveService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("statuses", Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<KnowledgeService.KnowledgeDTO> page(@RequestBody KnowledgeService.PageReq req) {
        return knowledgeService.page(req);
    }

    @PostMapping("/list")
    public List<KnowledgeService.KnowledgeDTO> list(@RequestBody KnowledgeService.ListReq req) {
        return knowledgeService.list(req);
    }

    @PostMapping("/detail")
    public KnowledgeService.KnowledgeDTO detail(@RequestBody KnowledgeService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedCollections(true);
        req.setNeedDatasource(true);
        return knowledgeService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public KnowledgeService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return knowledgeService.upsert(req.toReq(operator));
    }

    /**
     * 召回（向量检索）测试：传入文本，直接交由 {@link KnowledgeRetrieveService#retrieveByKnowledge} 在真实向量库上
     * 做一次检索，返回命中明细。
     * <p>
     * 知识库加载、数据源/向量模型解析、启用 Collection 过滤、documentId 过滤等全部由召回服务完成，
     * 与智能体 RAG 检索复用同一套实现，保证测试结果与线上行为一致。
     */
    @PostMapping("/recall-test")
    public RecallTestResp recallTest(@RequestBody @Validated RecallTestReq req) {
        Zssert.checkNonNull(req.getKnowledgeId(), "knowledgeId不能为空");
        Zssert.checkStringNotEmpty(req.getQuery(), "query不能为空");

        int topK = req.getTopK() != null ? req.getTopK() : KnowledgeRetrieveService.DEFAULT_TOP_K;
        List<KnowledgeRetrieveService.RetrieveResult> retrieveResults =
                knowledgeRetrieveService.retrieveByKnowledge(KnowledgeRetrieveService.KnowledgeRetrieveReq.builder()
                        .knowledgeId(req.getKnowledgeId())
                        .collectionId(req.getCollectionId())
                        .query(req.getQuery())
                        .topK(topK)
                        .similarityThreshold(req.getSimilarityThreshold())
                        .documentIds(req.getDocumentIds())
                        .onlyEnabledDocuments(req.getOnlyEnabledDocuments())
                        .build());

        RecallTestResp resp = new RecallTestResp();
        resp.setKnowledgeId(req.getKnowledgeId());
        resp.setQuery(req.getQuery());
        resp.setTopK(topK);
        for (KnowledgeRetrieveService.RetrieveResult retrieveResult : retrieveResults) {
            List<KnowledgeRetrieveService.Hit> hits =
                    Optional.ofNullable(retrieveResult.getHits()).orElse(List.of());
            CollectionResult cr = new CollectionResult();
            cr.setCollectionName(retrieveResult.getCollectionName());
            cr.setCollectionDistance(retrieveResult.getCollectionDistance());
            cr.setError(retrieveResult.getError());
            cr.setHitCount(hits.size());
            for (KnowledgeRetrieveService.Hit hit : hits) {
                Hit item = new Hit();
                item.setId(hit.getId());
                item.setScore(hit.getScore());
                item.setText(hit.getText());
                item.setMetadata(hit.getMetadata());
                cr.getHits().add(item);
            }
            resp.getResults().add(cr);
        }
        return resp;
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        /**
         * 数据源 id，该知识库下所有 Collection 统一落在这个向量库实例上
         */
        Long knowledgeDataSourceId;
        String code;
        String name;
        /**
         * 标签，直接传 JSON 数组
         */
        Set<String> tags;
        String description;
        EnableEnum status;
        /**
         * 向量（嵌入）模型凭证编码，关联 credential.code；文档切片后由该凭证下的嵌入模型向量化，必填
         */
        String credentialCode;
        /**
         * 向量（嵌入）模型编码，关联 model.code（type=EMBEDDING）；为空时取 credentialCode 凭证下的默认向量模型
         */
        String modelCode;

        public KnowledgeService.UpsertReq toReq(WebOperator operator) {
            if (id == null) {
                Zssert.checkStringNotEmpty(credentialCode, "向量模型凭证不能为空");
            }
            return KnowledgeService.UpsertReq.builder()
                    .knowledge(Knowledge.builder()
                            .id(id)
                            .knowledgeDataSourceId(knowledgeDataSourceId)
                            .code(code)
                            .name(name)
                            .tags(tags)
                            .description(description)
                            .status(status)
                            .credentialCode(credentialCode)
                            .modelCode(modelCode)
                            .build())
                    .scene(id == null ? "新增知识库" : "更新知识库")
                    .operator(operator)
                    .build();
        }
    }

    /**
     * 召回测试请求体。
     */
    @Data
    static class RecallTestReq {
        /**
         * 知识库 id（必填），用于定位数据源 / Collection / 向量模型
         */
        Long knowledgeId;
        /**
         * 限定检索的 Collection id；为空则检索该知识库下全部启用 Collection
         */
        Long collectionId;
        /**
         * 检索文本（必填）
         */
        String query;
        /**
         * 召回条数上限，默认 5
         */
        Integer topK;
        /**
         * 相似度阈值，低于该值的结果丢弃；为空表示不过滤
         */
        BigDecimal similarityThreshold;
        /**
         * 显式 documentId 过滤（字符串，与向量写入时的 metadata 对齐）；与 onlyEnabledDocuments 二选一，显式优先
         */
        List<String> documentIds;
        /**
         * 是否仅召回启用文档（复刻生产的"启用文档过滤"逻辑），默认 false
         */
        Boolean onlyEnabledDocuments;
    }

    /**
     * 召回测试响应。
     */
    @Data
    static class RecallTestResp {
        Long knowledgeId;
        String query;
        Integer topK;
        List<CollectionResult> results = new ArrayList<>();
    }

    /**
     * 单个 Collection 的召回明细。
     */
    @Data
    static class CollectionResult {
        String collectionName;
        /**
         * Collection 的距离度量方式（COSINE / EUCLID / DOT / MANHATTAN 等）
         */
        String collectionDistance;
        int hitCount;
        /**
         * 该 Collection 召回失败时的错误信息；成功为 null
         */
        String error;
        List<Hit> hits = new ArrayList<>();
    }

    /**
     * 单条命中。
     */
    @Data
    static class Hit {
        String id;
        Double score;
        String text;
        Map<String, Object> metadata;
    }
}
