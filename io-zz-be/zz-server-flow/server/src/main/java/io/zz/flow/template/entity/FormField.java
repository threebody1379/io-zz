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
import java.util.Map;

/**
 * 流程表单字段（与 {@link Form} 一对多）
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_form_field", autoResultMap = true)
public class FormField extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属表单ID
     */
    private Long formId;

    /**
     * 字段编码（表单内唯一）
     */
    private String code;

    /**
     * 字段名称/标签
     */
    private String name;

    /**
     * 字段类型
     */
    private Type type;

    /**
     * 显示排序（升序）
     */
    private Integer sort;

    /**
     * 默认值
     */
    private String defaultValue;

    /**
     * 占位提示
     */
    private String placeholder;

    /**
     * 样式/布局配置
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> style;

    /**
     * 选项（单选/多选等选择器类字段使用）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Map<String, Object>> options;

    @Getter
    public enum Type {
        TEXT("单行文本"),
        TEXTAREA("多行文本"),
        NUMBER("数字"),
        AMOUNT("金额"),
        PASSWORD("密码"),
        DATE("日期"),
        DATETIME("日期时间"),
        SINGLE_SELECTOR("单选"),
        MULTI_SELECTOR("多选"),
        USER_SELECTOR("人员选择"),
        ORG_SELECTOR("部门选择"),
        DIVIDER("分隔符"),
        ATTACHMENT("附件");

        private final String desc;

        Type(String desc) {
            this.desc = desc;
        }
    }

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        REQUIRED(1L << 0, "必填"),
        READONLY(1L << 1, "只读"),
        HIDDEN(1L << 2, "隐藏");

        private final long mask;
        private final String desc;
    }
}
