package io.zz.infra.dict.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 字典取值：挂在某个字典 {@link Dict} 下，一个字典可配多条取值。
 * <p>
 * 树形字典通过 parentId 自关联（顶级为 0）；列表字典 parentId 固定为 0。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "dict_value", autoResultMap = true)
public class DictValue extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 父级取值 id（dict_value.id）：树形字典用，顶级为 0
     */
    private Long parentId;

    /**
     * 所属字典 id（dict.id）
     */
    private Long dictId;

    /**
     * 取值编码（同一字典下唯一，业务侧按 code 匹配）
     */
    private String code;

    /**
     * 取值内容（文本或 JSON 字符串，解析方式由 valueType 决定）
     */
    private String value;

    /**
     * 取值内容类型
     */
    private ValueType valueType;

    /**
     * 优先级（数值越小越靠前，下拉选项按此排序）
     */
    private Integer priority;

    /**
     * 备注
     */
    private String remark;

    /**
     * 启用状态
     */
    private EnableEnum status;

    @Getter
    @AllArgsConstructor
    public enum ValueType {
        JSON_OBJECT("JSON对象"),
        TEXT("文本"),
        JSON_ARRAY("JSON数组"),
        ;

        private final String desc;
    }
}
