package io.zz.infra.oss.entity;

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

import java.util.Set;

/**
 * 对象存储桶配置（挂在某个服务商下，一个服务商可配多个桶）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "oss_provider_bucket", autoResultMap = true)
public class OssProviderBucket extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属服务商 id（oss_provider.id）
     */
    private Long providerId;

    /**
     * 桶名称（云厂商实际 bucket 名）
     */
    private String name;

    /**
     * 桶别名（业务侧标识，如 avatar / receipt；上传时按 alias 选桶）
     */
    private String alias;

    /**
     * 允许的文件后缀（小写，不含点；为空表示不限制），如 ["jpg", "png"]
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<String> allowSuffix;

    /**
     * 禁止的文件后缀（小写，不含点；优先于 allowSuffix 判断）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<String> forbiddenSuffix;

    /**
     * 单文件大小上限（字节）
     */
    private Long limitFileSize;

    /**
     * 访问权限（公共读 / 私有）
     */
    private AlcType alcType;

    /**
     * 优先级（数值越小优先级越高，多服务商时按此排序使用）
     */
    private Integer priority;

    /**
     * 启用状态
     */
    private EnableEnum status;

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        /**
         * 默认桶：调用方未指定别名时选择它
         */
        DEFAULT(1L << 0, "默认桶"),
        ;

        private final long mask;
        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum AlcType {
        PUBLIC("公共"),
        PRIVATE("私有"),
        ;
        private final String desc;
    }
}
