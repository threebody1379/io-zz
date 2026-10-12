package io.zz.agent.rag.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Set;

/**
 * 知识库 Collection：真实向量库里的一个集合，从属于 {@link Knowledge}。
 * <p>
 * 向量库实例由所属 {@link Knowledge} 的 {@link Knowledge#knowledgeDataSourceId} 统一决定，本表不再单独维护数据源。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "knowledge_collection", autoResultMap = true)
public class KnowledgeCollection extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属知识库 knowledge.id
     */
    private Long knowledgeId;

    /**
     * 冗余字段：所属向量数据源 knowledge_data_source.id，由所属 Knowledge 的 knowledgeDataSourceId 决定；
     * 用于在同一数据源下约束 Collection 名称唯一（一个知识库统一落在一个向量库实例上）
     */
    private Long knowledgeDataSourceId;

    /**
     * Collection 名称
     */
    private String name;

    /**
     * 标签（JSON 数组）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<String> tags;

    /**
     * 向量维度，通常 1024
     */
    private Integer embeddingDim;

    /**
     * 向量距离度量方式（与向量库一致，如 EUCLID / COSINE / DOT / MANHATTAN）
     */
    private Distance distance;

    /**
     * 简介：列表页对外展示的一句话描述
     */
    private String description;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 向量距离度量方式，与向量库（Qdrant）保持一致。
     * <p>
     * 枚举名（如 {@code EUCLID}）直接作为存储值落库；{@code OTHER} 用于承载向量库返回的、当前未枚举的距离类型。
     */
    @Getter
    @AllArgsConstructor
    public enum Distance {
        COSINE("余弦"),
        EUCLID("欧氏距离"),
        DOT("点积"),
        MANHATTAN("曼哈顿距离"),
        OTHER("其他");

        private final String desc;

        /**
         * 由枚举名（如 EUCLID）解析；空白返回 null，未知名称返回 {@link #OTHER}。
         */
        public static Distance fromCode(String code) {
            if (code == null || code.isBlank()) {
                return null;
            }
            try {
                return Distance.valueOf(code.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                return OTHER;
            }
        }
    }
}
