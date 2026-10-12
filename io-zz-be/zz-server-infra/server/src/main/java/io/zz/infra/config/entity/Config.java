package io.zz.infra.config.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 系统参数配置：每个后端服务按自身 {@code servername} 一份配置集合，具体条目见 {@link ConfigValue}。
 * <p>
 * 业务服务通过 {@code get-if-changed} 按自身 {@code servername} 拉取本服务系统参数，因此 servername 全局唯一。
 * 配置全局共享，不区分租户（无 tenant_id），仅面向后端服务提供系统参数。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "config", autoResultMap = true)
public class Config extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 服务名（全局唯一，业务服务按自身 servername 拉取本服务系统参数）
     */
    private String servername;

    /**
     * 结构类型：列表为平铺取值，树形通过 ConfigValue.parentId 组织层级
     */
    private Type type;

    /**
     * 启用状态
     */
    private EnableEnum status;

    /**
     * 备注
     */
    private String remark;

    /**
     * 水位, 每次更新了 configValue 该值+1
     */
    private Long watermark;

    @Getter
    @AllArgsConstructor
    public enum Type {
        TREE("树"),
        LIST("列表"),
        ;

        private final String desc;
    }
}
