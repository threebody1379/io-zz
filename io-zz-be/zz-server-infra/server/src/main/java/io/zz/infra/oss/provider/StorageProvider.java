package io.zz.infra.oss.provider;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.io.InputStream;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * OSS 抽象接口
 */
public interface StorageProvider {

    /**
     * 初始化服务商客户端（构建客户端、校验配置）。
     * <p>
     * config 为 oss_provider.config 原始 Map，各实现按自己的配置类
     * （LocalConfig / SecretConfig / SecretRegionConfig）用 JsonUtil 转换后使用。
     *
     * @param endpoint 访问端点（oss_provider.endpoint）
     * @param config   服务商配置（按服务商类型结构化的 Map），未配置时为 null
     */
    default void init(String endpoint, Map<String, Object> config) {

    }

    /**
     * 上传文件
     */
    ObjectMetaResp putObject(PutObjectReq req);


    /**
     * 获取对象元数据
     */
    ObjectMetaResp getObjectMeta(ObjectMetaReq req);

    /**
     * 批量对url签名
     */
    Map<String, String> getObjectUrls(Set<String> urls);


    void deleteObject(ObjectMetaReq req);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ObjectMetaReq {
        String bucketName;
        String objectName;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ObjectMetaResp {
        private String bucketName;

        private String objectName;

        private String contentType;

        private Long fileSize;

        private String eTag;

        private Instant modifyTime;

    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class PutObjectReq extends ObjectMetaReq {
        InputStream stream;
    }
}
