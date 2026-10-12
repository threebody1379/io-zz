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
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Set;

/**
 * 知识库：一个知识库下挂 N 个 Collection（{@link KnowledgeCollection}）与 N 篇文档（{@link KnowledgeDocument}）。
 * <p>
 * 一个知识库统一使用一种数据源（{@link KnowledgeDataSource}），其下所有 Collection 都落在同一向量库实例上。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "knowledge", autoResultMap = true)
public class Knowledge extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属向量数据源 knowledge_data_source.id，决定该知识库下所有 Collection 落在哪个向量库实例上
     */
    private Long knowledgeDataSourceId;

    /**
     * 向量（嵌入）模型凭证编码，关联 credential.code；
     * 文档切片后由该凭证下的嵌入模型做向量化，须与 Collection 的 embeddingDim 维度一致
     */
    private String credentialCode;

    /**
     * 向量（嵌入）模型编码，关联 model.code（type=EMBEDDING）；
     * 为空时取 {@link #credentialCode} 凭证下的默认向量模型
     */
    private String modelCode;

    /**
     * 知识库编码，租户内唯一
     */
    private String code;

    /**
     * 知识库名称
     */
    private String name;

    /**
     * 标签（JSON 数组）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<String> tags;

    /**
     * 简介：列表页对外展示的一句话描述
     */
    private String description;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;
}
