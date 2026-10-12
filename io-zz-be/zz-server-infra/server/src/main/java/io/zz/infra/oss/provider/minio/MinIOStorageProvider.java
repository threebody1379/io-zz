package io.zz.infra.oss.provider.minio;

import io.minio.*;
import io.minio.errors.ErrorResponseException;
import io.minio.errors.MinioException;
import io.zz.infra.oss.entity.OssProvider.SecretConfig;
import io.zz.infra.oss.provider.StorageProvider;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.springframework.beans.factory.config.BeanDefinition.SCOPE_PROTOTYPE;

/**
 * MinIO 实现（对应 {@code OssApi.OssProviderType.MIN_IO}，配置见 {@code OssProvider.SecretConfig}）。
 * <p>
 * 通过 {@link #init(String, Map)} 读取配置：
 * <ul>
 *     <li>{@code endpoint}：OssProvider.endpoint，如 {@code http://localhost:9000}（必填，需含 scheme 与端口）</li>
 *     <li>{@code config.accessKey}：AccessKey</li>
 *     <li>{@code config.accessSecret}：SecretKey（敏感字段，建议加密落库）</li>
 * </ul>
 * 客户端在 init 时构建（配置缺失直接抛异常，便于加载期暴露问题），缓存重建（重新 init）时释放旧连接。
 * 上传成功后 stat 一次回填完整元数据；{@link #getObjectUrls} 对存量对象逐个生成 GET 预签名 URL（默认 24h 有效）。
 */
@Component
@Scope(value = SCOPE_PROTOTYPE)
public class MinIOStorageProvider implements StorageProvider {

    /**
     * 预签名 URL 默认有效期
     */
    private static final int URL_EXPIRE_DAYS = 1;

    /**
     * 流式上传分片大小（objectSize 未知时 SDK 按此大小做分片上传）
     */
    private static final long PART_SIZE = 10L * 1024 * 1024;

    /**
     * 访问端点（如 http://localhost:9000）
     */
    private String endpoint;

    private String accessKey;
    private String accessSecret;

    /**
     * init 时构建的客户端（缓存重建时释放旧连接）
     */
    private MinioClient client;

    @Override
    public void init(String endpoint, Map<String, Object> config) {
        // 缓存重建时释放旧客户端，避免连接池泄漏
        closeQuietly(client);
        client = null;

        SecretConfig secretConfig = JsonUtil.convert(config, SecretConfig.class);
        this.endpoint = StringUtils.trimToNull(endpoint);
        Zssert.checkStringNotEmpty(endpoint, "Endpoint不能为空");
        Zssert.checkNonNull(secretConfig, "配置不能为空");
        Zssert.checkStringNotEmpty(secretConfig.getAccessKey(), "AccessKey不能为空");
        Zssert.checkStringNotEmpty(secretConfig.getAccessSecret(), "AccessSecret不能为空");
        this.client = MinioClient.builder()
                .endpoint(this.endpoint)
                .credentials(accessKey, accessSecret)
                .build();
    }

    /**
     * 返回 init 阶段构建的客户端（未初始化说明配置加载失败，快速失败提示）。
     */
    private MinioClient client() {
        if (client == null) {
            throw new IllegalStateException("MinIOStorageProvider 未初始化，请先调用 init()");
        }
        return client;
    }

    @Override
    public ObjectMetaResp putObject(PutObjectReq req) {
        try {
            MinioClient minio = client();
            // objectSize=-1：SDK 按 PART_SIZE 缓冲/分片上传，避免依赖调用方预先告知长度
            minio.putObject(PutObjectArgs.builder()
                    .bucket(req.getBucketName())
                    .object(req.getObjectName())
                    .stream(req.getStream(), -1L, PART_SIZE)
                    .build());
            // stat 一次回填 contentType/size/eTag（put 结果不含 contentLength）
            return toMeta(req.getBucketName(), req.getObjectName(),
                    minio.statObject(StatObjectArgs.builder()
                            .bucket(req.getBucketName())
                            .object(req.getObjectName())
                            .build()));
        } catch (MinioException e) {
            throw new RuntimeException("MinIO putObject 失败: " + req.getBucketName() + "/" + req.getObjectName(), e);
        }
    }

    @Override
    public ObjectMetaResp getObjectMeta(ObjectMetaReq req) {
        try {
            return toMeta(req.getBucketName(), req.getObjectName(),
                    client().statObject(StatObjectArgs.builder()
                            .bucket(req.getBucketName())
                            .object(req.getObjectName())
                            .build()));
        } catch (ErrorResponseException e) {
            if (e.response() != null && e.response().code() == 404) {
                return null;
            }
            throw new RuntimeException("MinIO statObject 失败: " + req.getBucketName() + "/" + req.getObjectName(), e);
        } catch (MinioException e) {
            throw new RuntimeException("MinIO statObject 失败: " + req.getBucketName() + "/" + req.getObjectName(), e);
        }
    }

    @Override
    public Map<String, String> getObjectUrls(Set<String> urls) {
        if (CollectionUtils.isEmpty(urls)) {
            return Map.of();
        }
        MinioClient minio = client();
        // 落库 url = {endpoint}/{bucketName}/{objectKey}：按 endpoint 前缀反解 bucket/key 后逐个生成 GET 预签名 URL
        Map<String, String> result = new LinkedHashMap<>();
        for (String url : urls) {
            String[] bucketKey = resolveBucketKey(endpoint, url);
            if (bucketKey == null) {
                // 无法反解的对象地址（非本服务商生成）：原样返回，避免误签名
                result.put(url, url);
                continue;
            }
            try {
                String signedUrl = minio.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                        .method(Http.Method.GET)
                        .bucket(bucketKey[0])
                        .object(bucketKey[1])
                        .expiry(URL_EXPIRE_DAYS, TimeUnit.DAYS)
                        .build());
                result.put(url, signedUrl);
            } catch (MinioException e) {
                throw new RuntimeException("MinIO getPresignedObjectUrl 失败: " + url, e);
            }
        }
        return result;
    }

    @Override
    public void deleteObject(ObjectMetaReq req) {
        try {
            client().removeObject(RemoveObjectArgs.builder()
                    .bucket(req.getBucketName())
                    .object(req.getObjectName())
                    .build());
        } catch (MinioException e) {
            throw new RuntimeException("MinIO removeObject 失败: " + req.getBucketName() + "/" + req.getObjectName(), e);
        }
    }

    private ObjectMetaResp toMeta(String bucketName, String objectName, StatObjectResponse stat) {
        return ObjectMetaResp.builder()
                .bucketName(bucketName)
                .objectName(objectName)
                .contentType(stat.headers().get("Content-Type"))
                .fileSize(stat.size() < 0 ? null : stat.size())
                .eTag(stat.etag())
                .modifyTime(stat.lastModified() == null ? null : stat.lastModified().toInstant())
                .build();
    }

    /**
     * 按 base={endpoint} 解析 {endpoint}/{bucket}/{key}，返回 [bucket, key]；无法解析返回 null。
     */
    private String[] resolveBucketKey(String base, String url) {
        if (base == null || url == null) {
            return null;
        }
        String prefix = base + "/";
        if (!url.startsWith(prefix)) {
            return null;
        }
        String rest = url.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash <= 0 || slash == rest.length() - 1) {
            return null;
        }
        return new String[]{rest.substring(0, slash), rest.substring(slash + 1)};
    }

    private static void closeQuietly(MinioClient minio) {
        if (minio == null) {
            return;
        }
        try {
            minio.close();
        } catch (Exception e) {
            // 释放失败不影响主流程
        }
    }
}
