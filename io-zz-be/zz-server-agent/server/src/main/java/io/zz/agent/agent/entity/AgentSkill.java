package io.zz.agent.agent.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.agent.skill.entity.Skill;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 智能体-技能关联表（子表）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "agent_skill", autoResultMap = true)
public class AgentSkill extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属智能体 {@link AgentDsl#getId()}
     */
    private Long agentId;

    /**
     * 技能 {@code io.zz.agent.skill.entity.Skill#getId()}
     */
    private Long skillId;

    /**
     * 绑定时填入, 默认覆盖 skill中的context
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Skill.Context> context;

    /**
     * 优先级，越小越优先（拼装系统提示词时按此顺序）
     */
    private Integer priority;
}
