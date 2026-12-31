package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 流程表单条目（与 {@link Form} 一对多）
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_form_item", autoResultMap = true)
public class FormItem extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属表单ID
     */
    private Long formId;

    /**
     * 条目编码（表单内唯一）
     */
    private String code;

    /**
     * 条目名称/标签
     */
    private String name;

    /**
     * 条目类型（存储设计器原始类型字符串，如 input/select；枚举仅作白名单与展示映射）
     */
    private String type;

    /**
     * 显示排序（升序）
     */
    private Integer sort;

    /**
     * 额外属性：组件 props（含 placeholder 等）、默认值 value、校验 validate、选项 options 等（json 存储）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> props;

    /**
     * 支持的条目类型（设计器原始类型）。
     * <p>同时承担两职：① web-options 的 fieldTypes 展示映射；② upsert 时对入参 type 做白名单校验。
     * 新增设计器组件时在此追加即可，无需改动其它逻辑。</p>
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        INPUT("input", "单行文本"),
        TEXTAREA("textarea", "多行文本"),
        NUMBER("number", "数字"),
        AMOUNT("amount", "金额"),
        PASSWORD("password", "密码"),
        DATE("date", "日期"),
        DATETIME("datetime", "日期时间"),
        TIME("time", "时间"),
        SELECT("select", "单选"),
        RADIO("radio", "单选"),
        CHECKBOX("checkbox", "多选"),
        SWITCH("switch", "开关"),
        RATE("rate", "评分"),
        SLIDER("slider", "滑块"),
        CASCADER("cascader", "级联选择"),
        COLOR("color-picker", "颜色"),
        UPLOAD("upload", "附件"),
        DIVIDER("divider", "分割线"),
        USER_PICKER("user-picker", "用户选择"),
        ORG_PICKER("org-picker", "组织选择"),
        REGION("region", "省市区"),
        MAP("map", "地图");

        private final String code;
        private final String desc;

        private static final Map<String, Type> CODE_MAP = Arrays.stream(values())
                .collect(Collectors.toMap(Type::getCode, t -> t));

        /** 入参 type 是否在白名单内（null/空由 DB 默认值兜底，视为合法） */
        public static boolean isSupported(String code) {
            return code == null || CODE_MAP.containsKey(code);
        }
    }
}
