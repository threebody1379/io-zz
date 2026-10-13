package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 流程模版
 */
public class Template extends UpsertTenantEntity {

    /**
     * 部门ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long categoryId;

    private String code;

    private String name;

    private String icon;

    private String formId;

    private String flowableDefId;

    private Integer version;

    private Status status;

    private StartScopeEnum startScope;

    /**
     * 如果是自定义数据范围, 可能是orgId 也可能是userId
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Long> dataScopeIds;

    /**
     * 流程管理员
     */
    private Long ownerId;
    private String ownerName;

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
        CUSTOM_ORG("自定义数据", 40),
        CUSTOM_USER("自定义数据", 40),
        SELF("仅本人数据", 50);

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
