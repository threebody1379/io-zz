package io.zz.agent.graph.factory.impl.hook;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 单个知识库的 RAG 检索规格：由 {@code RagHookBuilder} 在智能体构建时按绑定关系解析得到，
 * 供 {@link RAGAgentHook} 在 {@code BEFORE_AGENT} 阶段做一次检索。
 * <p>
 * 一个知识库（{@link io.zz.agent.rag.entity.Knowledge}）下可挂多个 Collection
 * （{@link io.zz.agent.rag.entity.KnowledgeCollection}），故本规格内含 {@link #collections} 列表，
 * 检索时逐个 Collection 查询后合并。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeRagSpec {

    /**
     * 知识库 id
     */
    private Long knowledgeId;

    /**
     * 知识库名称，仅用于日志定位
     */
    private String knowledgeName;

    /**
     * 所属向量数据源 code，用于 {@code DataSourceService} 解析连接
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
     * 该知识库下参与检索的 Collection 列表
     */
    private List<CollectionRagSpec> collections;

    /**
     * 单个 Collection 的检索规格。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CollectionRagSpec {

        /**
         * Collection id
         */
        private Long collectionId;

        /**
         * 向量库中的 collection 名称
         */
        private String collectionName;

        /**
         * 检索返回条数上限，为空时取默认值
         */
        private Integer topK;

        /**
         * 向量维度，用于构建与 collection 维度一致的嵌入模型
         */
        private Integer embeddingDim;

        /**
         * 相似度阈值，低于该值的结果丢弃；为空表示不过滤
         */
        private BigDecimal similarityThreshold;

        /**
         * 参与本次检索的「启用文档」id 列表（字符串，与向量写入时的 {@code documentId} metadata 对齐）。
         * <p>
         * 由 {@code RagHookBuilder} 按 Collection 聚合该库下状态为 ENABLE 的文档得到。
         * 非空时检索会附加 {@code documentId in (...)} 过滤，仅召回启用文档的切片；
         * 为 {@code null} 表示不过滤（如该 Collection 未关联任何文档记录的兜底场景）。
         */
        private List<String> documentIds;

        /**
         * 文档 id → 文档标题（取自 {@link io.zz.agent.rag.entity.KnowledgeDocument#getTitle()}）。
         * <p>
         * 构建期一次性装配好，检索后据此回填命中文档的标题，避免落库 / 下发引用时再查一次文档表。
         */
        private Map<String, String> documentTitles;
    }
}
