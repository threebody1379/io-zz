package io.zz.infra.config.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 配置项：挂在某个配置 {@link Config} 下，一个配置集可含多条配置项（键值对）。
 * <p>
 * 树形配置通过 parentId 自关联（顶级为 0）；列表配置 parentId 固定为 0。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "config_value", autoResultMap = true)
public class ConfigValue extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 父级取值 id（config_value.id）：树形配置用，顶级为 0
     */
    private Long parentId;

    /**
     * 所属配置 id（config.id）
     */
    private Long configId;

    /**
     * 配置项编码（同一配置下唯一，业务侧按 code 匹配取配置）
     */
    private String code;

    /**
     * 配置内容（文本或 JSON 字符串，解析方式由 valueType 决定）
     */
    private String value;

    /**
     * 配置内容类型
     */
    private ValueType valueType;

    /**
     * 优先级（数值越小越靠前）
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
