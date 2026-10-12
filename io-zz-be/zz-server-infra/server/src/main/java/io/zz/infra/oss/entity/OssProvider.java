package io.zz.infra.oss.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.infra.oss.api.OssApi;
import io.zz.infra.oss.provider.StorageProvider;
import io.zz.infra.oss.provider.aliyun.AliOssStorageProvider;
import io.zz.infra.oss.provider.local.LocalStorageProvider;
import io.zz.infra.oss.provider.minio.MinIOStorageProvider;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 对象存储服务商配置（如 阿里云 OSS / 腾讯云 COS / MinIO 等）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "oss_provider", autoResultMap = true)
public class OssProvider extends UpsertTenantEntity {
    public static final Map<OssApi.OssProviderType, OssProviderConfig> PROVIDER_CONFIG = Map.of(
            OssApi.OssProviderType.LOCAL, OssProviderConfig.builder()
                    .configClass(LocalConfig.class)
                    .storageProviderClass(LocalStorageProvider.class)
                    .build(),
            OssApi.OssProviderType.ALI_OSS, OssProviderConfig.builder()
                    .configClass(SecretRegionConfig.class)
                    .storageProviderClass(AliOssStorageProvider.class)
                    .build(),
            OssApi.OssProviderType.MIN_IO, OssProviderConfig.builder()
                    .configClass(SecretConfig.class)
                    .storageProviderClass(MinIOStorageProvider.class)
                    .build()
    );


    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 类型
     */
    private OssApi.OssProviderType type;

    /**
     * 访问端点（endpoint）
     */
    private String endpoint;

    /**
     * 配置
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /**
     * 优先级（数值越小优先级越高，多服务商时按此排序使用）
     */
    private Integer priority;

    /**
     * 启用状态
     */
    private EnableEnum status;


    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OssProviderConfig {
        /**
         * 该类型服务商的结构化配置类（init 前由 {@link #PROVIDER_CONFIG} 映射把 config 转成该类型对象）
         */
        Class<?> configClass;
        Class<? extends StorageProvider> storageProviderClass;
    }

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        /**
         * 默认服务商：调用方未指定类型时选择它
         */
        DEFAULT(1L << 0, "默认服务商"),
        ;

        private final long mask;
        private final String desc;
    }

    /**
     * 无额外配置的服务商（如本地文件存储）。
     * 必须是 static 内部类：Jackson 反序列化非静态成员类需要外部类实例，会失败。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LocalConfig {
        /**
         * 本地存储根目录（必填，缺失时初始化即失败）
         */
        private String rootPath;
    }

    /**
     * 仅需密钥的服务商配置（如 MinIO：endpoint + accessKey/accessSecret）。
     * 必须是 static 内部类：Jackson 反序列化非静态成员类需要外部类实例，会失败。
     */
    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SecretConfig {
        /**
         * AccessKey
         */
        private String accessKey;

        /**
         * AccessSecret（敏感字段，落库建议加密存储）
         */
        private String accessSecret;
    }

    /**
     * 密钥 + 地域的服务商配置（如阿里云 OSS：还需要 region 才能构建客户端）。
     */
    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class SecretRegionConfig extends SecretConfig {
        /**
         * 区域（region）
         */
        private String region;
    }
}
