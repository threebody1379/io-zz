package io.zz.agent.rag.service;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识库召回服务：统一封装「把查询文本向量化，并在真实向量库上做一次 similaritySearch」的能力。
 * <p>
 * 提供两档入口：
 * <ul>
 *     <li>{@link #retrieve} / {@link #retrieveContext}：面向已自行装配好检索配置的调用方（如智能体 {@code RAGAgentHook}），
 *     只负责执行检索；</li>
 *     <li>{@link #retrieveByKnowledge}：面向只需给出知识库 id + 查询文本的调用方（如召回测试接口），
 *     由本服务内部完成知识库加载、数据源/向量模型解析、启用 Collection 过滤与 documentId 过滤解析。</li>
 * </ul>
 * 检索链路的细节——数据源解析、嵌入模型构建（含降维）、Collection 定位、topK / 相似度阈值 /
 * {@code documentId} 过滤——全部收敛在实现中，避免多处重复实现导致行为漂移。
 * <p>
 * 请求/返回模型定义在接口内部，Controller 与 Hook 直接组装这些模型。
 */
public interface KnowledgeRetrieveService {

    /**
     * 未配置 topK 时的默认召回条数。
     */
    int DEFAULT_TOP_K = 5;

    /**
     * 写入向量时用于标识所属文档的 metadata key，过滤条件与之对齐（字符串）。
     */
    String DOCUMENT_ID_KEY = "documentId";

    /**
     * 执行一次召回：逐 Collection 查询真实向量库，返回每个 Collection 的命中明细。
     * <p>
     * 单个 Collection 检索失败会被捕获并写入 {@link RetrieveResult#getError()}，不影响其它 Collection；
     * 数据源不可用等致命错误则直接抛出，由调用方决定是否降级。
     */
    List<RetrieveResult> retrieve(RetrieveRequest request);

    /**
     * 便捷方法：执行召回并把命中文本按顺序合并去重为一个上下文字符串。
     */
    String retrieveContext(RetrieveRequest request);

    /**
     * 便捷方法：对多个召回请求（如智能体绑定的多个知识库）依次召回，命中文本合并去重后返回。
     * <p>
     * 单个请求失败（如数据源不可用）只告警跳过，不阻断其它知识库的召回。
     */
    String retrieveContext(List<RetrieveRequest> requests);

    /**
     * 按知识库配置直接召回：内部完成知识库加载、数据源/向量模型解析、启用 Collection 过滤与 documentId 过滤解析，
     * 再交由 {@link #retrieve} 执行检索。供召回测试等无需自行装配检索请求的调用方直接使用。
     */
    List<RetrieveResult> retrieveByKnowledge(KnowledgeRetrieveReq request);

    /**
     * 把召回结果的命中文本按出现顺序合并去重为一个上下文字符串；
     * 需要「既拿到上下文、又保留命中的 documentId 等 metadata」的调用方（如 {@code RAGAgentHook}）
     * 直接走 {@link #retrieve} + 本方法即可，无需再调一次 {@link #retrieveContext} 重复检索。
     */
    default String joinContext(List<RetrieveResult> results) {
        Set<String> chunks = new LinkedHashSet<>();
        collectTexts(results, chunks);
        return String.join(System.lineSeparator() + System.lineSeparator(), chunks);
    }

    /**
     * 把召回结果中有文本的命中切片按序收进 {@code chunks}（去重由调用方的集合类型决定）。
     */
    static void collectTexts(List<RetrieveResult> results, Set<String> chunks) {
        if (CollectionUtils.isEmpty(results)) {
            return;
        }
        for (RetrieveResult result : results) {
            if (CollectionUtils.isEmpty(result.getHits())) {
                continue;
            }
            for (Hit hit : result.getHits()) {
                if (hit != null && StringUtils.hasText(hit.getText())) {
                    chunks.add(hit.getText());
                }
            }
        }
    }

    /**
     * 一次召回请求：定位数据源 + 向量模型 + 一组目标 Collection。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RetrieveRequest {

        /**
         * 向量数据源 code，用于数据源派发中心解析连接
         */
        private String dataSourceCode;

        /**
         * 向量模型凭证编码
         */
        private String credentialCode;

        /**
         * 向量模型编码，为空时取凭证下的默认向量模型
         */
        private String modelCode;

        /**
         * 查询文本
         */
        private String query;

        /**
         * 参与本次召回的目标 Collection
         */
        private List<RetrieveCollection> collections;
    }

    /**
     * 单个 Collection 的召回参数。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RetrieveCollection {

        /**
         * 向量库中的 collection 名称
         */
        private String collectionName;

        /**
         * 向量维度，用于构建与 collection 维度一致的嵌入模型（降维）
         */
        private Integer embeddingDim;

        /**
         * 召回条数上限，为空时取 {@link #DEFAULT_TOP_K}
         */
        private Integer topK;

        /**
         * 相似度阈值，低于该值的结果丢弃；为空表示不过滤
         */
        private BigDecimal similarityThreshold;

        /**
         * 参与本次召回的文档 id 列表（字符串，与向量写入时的 {@code documentId} metadata 对齐）；
         * 非空时附加 {@code documentId in (...)} 过滤；为空表示不过滤
         */
        private List<String> documentIds;

        /**
         * 距离度量方式名称（COSINE / EUCLID / DOT / MANHATTAN 等），仅作为结果回显，不参与检索
         */
        private String distance;
    }

    /**
     * 单个 Collection 的召回结果。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RetrieveResult {

        /**
         * 向量库中的 collection 名称
         */
        private String collectionName;

        /**
         * 距离度量方式名称，随请求中的 {@link RetrieveCollection#getDistance()} 回显；未提供时为 null
         */
        private String collectionDistance;

        /**
         * 命中切片列表
         */
        private List<Hit> hits;

        /**
         * 该 Collection 召回失败时的错误信息；成功为 null
         */
        private String error;
    }

    /**
     * 单条命中切片。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class Hit {

        /**
         * 向量库中的切片 id
         */
        private String id;

        /**
         * 相似度得分
         */
        private Double score;

        /**
         * 切片文本
         */
        private String text;

        /**
         * 切片 metadata（含 documentId 等）
         */
        private Map<String, Object> metadata;
    }

    /**
     * 按知识库召回请求：只需给出知识库与查询文本，其余检索配置由服务按知识库配置解析。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class KnowledgeRetrieveReq {

        /**
         * 知识库 id（必填），用于定位数据源 / Collection / 向量模型
         */
        private Long knowledgeId;

        /**
         * 限定检索的 Collection id；为空则检索该知识库下全部启用 Collection
         */
        private Long collectionId;

        /**
         * 查询文本（必填）
         */
        private String query;

        /**
         * 召回条数上限，为空时取 {@link #DEFAULT_TOP_K}
         */
        private Integer topK;

        /**
         * 相似度阈值，低于该值的结果丢弃；为空表示不过滤
         */
        private BigDecimal similarityThreshold;

        /**
         * 显式 documentId 过滤（字符串，与向量写入时的 metadata 对齐）；与 onlyEnabledDocuments 二选一，显式优先
         */
        private List<String> documentIds;

        /**
         * 是否仅召回启用文档（复刻生产的"启用文档过滤"逻辑），默认 false
         */
        private Boolean onlyEnabledDocuments;
    }
}
