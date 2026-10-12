package io.zz.agent.agent.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 智能体-知识库关联表（子表）：一个智能体可挂载多个知识库，问答时按挂载关系检索对应知识库。
 * <p>
 * 与 {@link AgentSkill} / {@link AgentTool} 同属智能体的"能力挂载"子表，故沿用其字段约定：
 * 存 {@code agentId} 外键 + 目标实体 {@code id} + 冗余 {@code code}（便于列表展示/过滤，不用回表）。
 * <p>
 * 检索参数（{@link #topK} / {@link #similarityThreshold}）属于"使用方策略"，随绑定关系维护：
 * 同一知识库被不同智能体绑定时可各自设定召回偏好；绑定的知识库下所有 Collection 共用此参数。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "agent_knowledge", autoResultMap = true)
public class AgentKnowledge extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属智能体 {@link io.zz.agent.agent.entity.AgentDsl#getId()}
     */
    private Long agentId;

    /**
     * 知识库 {@code io.zz.agent.rag.entity.Knowledge#getId()}
     */
    private Long knowledgeId;

    /**
     * 知识库编码 {@code io.zz.agent.rag.entity.Knowledge#getCode()}，租户内唯一；
     * 冗余存储便于列表展示与"按知识库反查已挂载智能体"，不用回表。
     */
    private String knowledgeCode;

    /**
     * 召回条数上限（绑定时设置）：该知识库参与 RAG 检索时每个 Collection 的返回条数上限；为空取默认值
     */
    private Integer topK;

    /**
     * 相似度阈值（绑定时设置）：低于该值的结果丢弃；为空表示不过滤
     */
    private BigDecimal similarityThreshold;
}
