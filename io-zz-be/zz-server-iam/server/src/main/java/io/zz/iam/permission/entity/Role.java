package io.zz.iam.permission.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 角色表
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_role", autoResultMap = true)
public class Role extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 父角色ID
     */
    private Long parentId;

    /**
     * id路径 分号: 分割
     */
    private String idPath;

    /**
     * 名称
     */
    private String name;

    /**
     * 账户输入 eg: admin
     */
    private String code;

    /**
     * 排序
     */
    private Integer priority;

    /**
     * 状态
     */
    private EnableEnum status;

    /**
     * 数据范围
     */
    private DataScopeEnum dataScope;

    /**
     * 如果是自定义数据范围, 则记录orgIds
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Long> dataScopeOrgIds;


    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        /**
         * 超级管理员（拥有全部权限）
         */
        SUPER_ADMIN(1L << 0, "超级管理员"),
        ;

        private final long mask;
        private final String desc;
    }

    /**
     * 已启用的特性集合
     */
    public Set<Feature> getFeatures() {
        return BitMask.getEnabledBitMasks(Feature.values(), getFeature());
    }
}
