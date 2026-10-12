package io.zz.agent.rag.datasource;

import io.zz.agent.rag.entity.KnowledgeCollection.Distance;
import lombok.Data;

/**
 * 向量库单个 collection 的元信息快照（固定结构，替代原先的 Map）。
 */
@Data
public class CollectionDetail {
    /**
     * 向量库状态，如 Green / Yellow / Red
     */
    private String status;
    /**
     * 已索引的点数
     */
    private Long pointsCount;
    /**
     * 段数量
     */
    private Long segmentsCount;
    /**
     * 向量维度，由向量库 vectors.size 翻译
     */
    private Integer embeddingDim;
    /**
     * 距离度量方式，由向量库 vectors.distance 翻译为本枚举
     */
    private Distance distance;
}
