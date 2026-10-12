package io.zz.infra.oss.provider.aliyun;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.PresignOptions;
import com.aliyun.sdk.service.oss2.credentials.StaticCredentialsProvider;
import com.aliyun.sdk.service.oss2.exceptions.ServiceException;
import com.aliyun.sdk.service.oss2.models.*;
import com.aliyun.sdk.service.oss2.transport.BinaryData;
import io.zz.infra.oss.entity.OssProvider.SecretRegionConfig;
import io.zz.infra.oss.provider.StorageProvider;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.springframework.beans.factory.config.BeanDefinition.SCOPE_PROTOTYPE;

/**
 * 阿里云 OSS 实现（对应 {@code OssApi.OssProviderType.ALI_OSS}，配置见 {@code OssProvider.SecretRegionConfig}）。
 * <p>
 * 通过 {@link #init(String, Map)} 读取配置：
 * <ul>
 *     <li>{@code endpoint}：OssProvider.endpoint，如 {@code https://oss-cn-hangzhou.aliyuncs.com}（缺 scheme 自动补 https）</li>
 *     <li>{@code config.accessKey}：AccessKey ID</li>
 *     <li>{@code config.accessSecret}：AccessKey Secret（敏感字段，建议加密落库）</li>
 *     <li>{@code config.region}：Bucket 所在地域，如 {@code cn-hangzhou}（必填）</li>
 * </ul>
 * 客户端在 init 时构建（配置缺失直接抛异常，便于加载期暴露问题），缓存重建（重新 init）时释放旧连接。
 * 上传成功后 HEAD 一次回填完整元数据；{@link #getObjectUrls} 对存量对象逐个生成 GET 预签名 URL（默认 24h 有效）。
 */
@Component
@Scope(value = SCOPE_PROTOTYPE)
public class AliOssStorageProvider implements StorageProvider {

    /**
     * 预签名 URL 默认有效期
     */
    private static final Duration URL_EXPIRE = Duration.ofHours(24);

    /**
     * 访问端点（访问域名，如 https://oss-cn-hangzhou.aliyuncs.com；为空时由 region 推导）
     */
    private String endpoint;

    /**
     * init 时构建的同步客户端（缓存重建时释放旧连接）
     */
    private OSSClient client;

    @Override
    public void init(String endpoint, Map<String, Object> config) {
        // 缓存重建时释放旧客户端，避免连接池泄漏
        closeQuietly(client);
        client = null;

        SecretRegionConfig ossConfig = JsonUtil.convert(config, SecretRegionConfig.class);
        Zssert.checkNonNull(ossConfig, "配置不能为空");
        this.endpoint = trimTrailingSlash(endpoint);
        Zssert.checkStringNotEmpty(ossConfig.getRegion(), "REGION 不能为空");
        Zssert.checkStringNotEmpty(ossConfig.getAccessKey(), "AccessKey不能为空");
        Zssert.checkStringNotEmpty(ossConfig.getAccessSecret(), "AccessSecret不能为空");
        this.client = OSSClient.newBuilder()
                .credentialsProvider(new StaticCredentialsProvider(ossConfig.getAccessKey(), ossConfig.getAccessSecret()))
                .region(ossConfig.getRegion())
                .endpoint(ensureScheme(this.endpoint))
                .build();
    }

    /**
     * 返回 init 阶段构建的客户端（未初始化说明配置加载失败，快速失败提示）。
     */
    private OSSClient client() {
        if (client == null) {
            throw new IllegalStateException("AliOssStorageProvider 未初始化，请先调用 init()");
        }
        return client;
    }

    @Override
    public ObjectMetaResp putObject(PutObjectReq req) {
        OSSClient oss = client();
        PutObjectResult put = oss.putObject(PutObjectRequest.newBuilder()
                .bucket(req.getBucketName())
                .key(req.getObjectName())
                .body(BinaryData.fromStream(req.getStream()))
                .build());
        // 上传成功后 HEAD 一次回填 contentType/size/eTag（put 结果不含 contentLength）
        HeadObjectResult head = oss.headObject(HeadObjectRequest.newBuilder()
                .bucket(req.getBucketName())
                .key(req.getObjectName())
                .build());
        return toMeta(req.getBucketName(), req.getObjectName(), head);
    }

    @Override
    public ObjectMetaResp getObjectMeta(ObjectMetaReq req) {
        try {
            HeadObjectResult head = client().headObject(HeadObjectRequest.newBuilder()
                    .bucket(req.getBucketName())
                    .key(req.getObjectName())
                    .build());
            return toMeta(req.getBucketName(), req.getObjectName(), head);
        } catch (ServiceException e) {
            if (e.statusCode() == 404) {
                return null;
            }
            throw e;
        }
    }

    @Override
    public Map<String, String> getObjectUrls(Set<String> urls) {
        if (CollectionUtils.isEmpty(urls)) {
            return Map.of();
        }
        OSSClient oss = client();
        // 落库 url = {endpoint}/{bucketName}/{objectKey}：按 endpoint 前缀反解 bucket/key 后逐个生成 GET 预签名 URL
        String base = (endpoint == null) ? null : endpoint;
        Map<String, String> result = new LinkedHashMap<>();
        for (String url : urls) {
            String[] bucketKey = resolveBucketKey(base, url);
            if (bucketKey == null) {
                // 无法反解的对象地址（非本服务商生成）：原样返回，避免误签名
                result.put(url, url);
                continue;
            }
            PresignResult presign = oss.presign(GetObjectRequest.newBuilder()
                            .bucket(bucketKey[0])
                            .key(bucketKey[1])
                            .build(),
                    PresignOptions.newBuilder().expiration(URL_EXPIRE).build());
            result.put(url, presign.url());
        }
        return result;
    }

    @Override
    public void deleteObject(ObjectMetaReq req) {
        client().deleteObject(DeleteObjectRequest.newBuilder()
                .bucket(req.getBucketName())
                .key(req.getObjectName())
                .build());
    }

    private ObjectMetaResp toMeta(String bucketName, String objectName, HeadObjectResult head) {
        return ObjectMetaResp.builder()
                .bucketName(bucketName)
                .objectName(objectName)
                .contentType(head.contentType())
                .fileSize(head.contentLength())
                .eTag(head.eTag())
                .modifyTime(parseHttpDate(head.lastModified()))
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

    private static Instant parseHttpDate(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        try {
            return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String trimTrailingSlash(String value) {
        return StringUtils.isBlank(value) ? null : value.replaceAll("/+$", "");
    }

    /**
     * endpoint 缺 scheme 时自动补 https，供 SDK 建连使用。
     */
    private static String ensureScheme(String endpoint) {
        if (StringUtils.isBlank(endpoint)) {
            return null;
        }
        return (endpoint.startsWith("http://") || endpoint.startsWith("https://"))
                ? endpoint
                : "https://" + endpoint;
    }

    private static void closeQuietly(OSSClient oss) {
        if (oss == null) {
            return;
        }
        try {
            oss.close();
        } catch (Exception e) {
            // 释放失败不影响主流程
        }
    }
}
