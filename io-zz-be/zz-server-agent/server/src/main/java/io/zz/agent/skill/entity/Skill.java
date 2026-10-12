package io.zz.agent.skill.entity;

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

import java.util.List;

/**
 * 用户技能：保存用户上传的 skill（如文件/定义的资源地址）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "skill", autoResultMap = true)
public class Skill extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 技能编码，租户内唯一
     */
    private String code;

    /**
     * 技能名称
     */
    private String name;

    /**
     * 技能描述
     */
    private String description;

    /**
     * 技能资源地址：上传后的存放路径或访问 URL
     */
    private String uri;

    /**
     * 上传时的原始文件名，下载时作为下载文件名使用
     */
    private String filename;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 技能上下文：对象数组，含 key / description / required / value；
     * 被 agent 绑定时可由 {@code AgentSkill.context} 覆盖。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Context> context;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Context {
        String key;
        String description;
        Boolean required;
        String value;
    }
}
