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

import java.util.Map;

/**
 * 流程表单定义（表单头，条目见 {@link FormItem}）
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_form", autoResultMap = true)
public class Form extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 表单编码（租户内唯一）
     */
    private String code;

    /**
     * 表单名称
     */
    private String name;

    /**
     * 表单说明
     */
    private String description;

    /**
     * 版本号
     */
    private Integer version;


    /**
     * 额外属性（设计器 option 全局配置等），json 存储
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> props;

    /**
     * 状态：DRAFT 草稿 / ENABLED 启用 / DISABLED 停用
     */
    private Status status;

    public enum Status {
        DRAFT,
        ENABLED,
        DISABLED,
    }

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }
}
