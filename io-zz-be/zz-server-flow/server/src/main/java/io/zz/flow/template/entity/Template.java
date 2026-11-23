package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 审批流程定义（模板）
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_template", autoResultMap = true)
public class Template extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 流程分类ID
     */
    private Long categoryId;

    /**
     * 流程编码（租户内唯一）
     */
    private String code;

    /**
     * 流程名称
     */
    private String name;

    /**
     * 流程说明
     */
    private String description;

    /**
     * 图标
     */
    private String icon;

    /**
     * 关联表单ID
     */
    private Long formId;

    /**
     * Flowable 流程定义ID（部署后返回）
     */
    private String flowableDefId;

    /**
     * BPMN 2.0 流程定义 XML（流程设计器产物，部署时以此为源）
     */
    private String bpmnXml;

    /**
     * 版本号
     */
    private Integer version;

    /**
     * 显示顺序（升序）
     */
    private Integer priority;

    /**
     * 状态：DRAFT 草稿 / ENABLED 启用 / DISABLED 停用
     */
    private Status status;

    /**
     * 可发起的数据范围
     */
    private StartScopeEnum startScope;

    /**
     * 自定义数据范围ID列表（CUSTOM_ORG 时为组织ID，CUSTOM_USER 时为人员ID）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Long> dataScopeIds;

    /**
     * 流程管理员ID
     */
    private Long ownerPersonId;

    /**
     * 流程管理员姓名
     */
    private String ownerPersonName;

    public enum Status {
        DRAFT,
        ENABLED,
        DISABLED,
    }

    @Getter
    @AllArgsConstructor
    public enum StartScopeEnum {
        ALL("所有数据", 10),
        ORG("本部门数据", 20),
        ORG_AND_CHILD("本部门及子部门数据", 30),
        CUSTOM_ORG("自定义组织", 40),
        CUSTOM_USER("自定义用户", 50),
        SELF("仅本人数据", 60);

        private final String desc;
        private final Integer priority;
    }

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        SYSTEM_ONLY(1L << 0, "只能系统发起"),
        ;

        private final long mask;
        private final String desc;
    }
}
