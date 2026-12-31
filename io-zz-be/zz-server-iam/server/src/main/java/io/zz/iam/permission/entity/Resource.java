package io.zz.iam.permission.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 资源表（菜单/按钮等）
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_resource", autoResultMap = true)
public class Resource extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 资源名称
     */
    private String name;

    /**
     * 父资源ID
     */
    private Long parentId;

    /**
     * id路径 分号: 分割
     */
    private String idPath;

    /**
     * 所属应用ID
     */
    private Long appId;

    /**
     * 显示顺序
     */
    private Integer priority;

    /**
     * 资源图标
     */
    private String icon;

    /**
     * 路由地址
     */
    private String path;

    /**
     * 路由参数，键值对形式，eg: {"tab":"setting"}
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> params;

    /**
     * 类型（M目录 C菜单 F按钮）
     */
    private ResourceType resourceType;

    /**
     * 权限字符串, eg: admin:sms:list
     */
    private String permission;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    @Getter
    @AllArgsConstructor
    public enum ResourceType {
        M("目录"),
        C("菜单"),
        F("按钮");
        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        /**
         * 外链（path 为外部地址时启用）
         */
        EXTERNAL_LINK(1L << 0, "外链"),
        ;

        private final long mask;
        private final String desc;
    }
}
