package io.zz.infra.oss.provider.local;

import io.zz.infra.oss.entity.OssProvider.LocalConfig;
import io.zz.infra.oss.provider.StorageProvider;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.springframework.beans.factory.config.BeanDefinition.SCOPE_PROTOTYPE;

/**
 * 本地文件系统实现（对应 {@code OssApi.OssProviderType.LOCAL}，配置 {@code LocalConfig}）。
 * <p>
 * 对象存储到本地磁盘：{rootPath}/{bucketName}/{objectName}。
 * 通过 {@link #init(String, Object)} 读取配置：
 * <ul>
 *     <li>{@code endpoint}：OssProvider.endpoint，作为对外可访问的基础 URL（可选，缺省使用相对路径）</li>
 *     <li>{@code config.rootPath}：本地存储根目录（可选，缺省为当前工作目录下的 {@code oss-data}）</li>
 * </ul>
 * 注意：本地存储仅适用于开发/演示或单节点部署。多节点/容器化场景应改用对象存储（如 AliOSS/MinIO）。
 * 对外访问需由调用方把 {@code endpoint} 指向可读取 {@code rootPath} 的静态资源服务（如 Spring 静态资源映射）。
 */
@Component
@Scope(value = SCOPE_PROTOTYPE)
public class LocalStorageProvider implements StorageProvider {

    /** 本地存储根目录 */
    private Path rootPath;

    /** 访问端点（作为对外可访问的基础 URL；为空时使用相对路径） */
    private String endpoint;

    @Override
    public void init(String endpoint, Map<String, Object> config) {
        this.endpoint = StringUtils.trimToNull(endpoint);
        LocalConfig localConfig = JsonUtil.convert(config, LocalConfig.class);
        String root = (localConfig == null) ? null : localConfig.getRootPath();
        Zssert.isTrue(StringUtils.isNotBlank(root), ResultCode.INVALID_PARAMS,
                "本地存储缺少 rootPath 配置，请检查 oss_provider.config");
        this.rootPath = Paths.get(root).toAbsolutePath().normalize();
        try {
            // 初始化时创建根目录，避免首次上传才暴露权限/路径问题
            Files.createDirectories(rootPath);
        } catch (IOException e) {
            throw new IllegalStateException("本地存储根目录创建失败: " + rootPath, e);
        }
    }

    /**
     * 解析对象在本地的完整路径，并做路径穿越防护。
     */
    private Path resolvePath(String bucketName, String objectName) {
        if (rootPath == null) {
            throw new IllegalStateException("LocalStorageProvider 未初始化（rootPath 为空），请先调用 init()");
        }
        if (objectName == null || objectName.isBlank()) {
            throw new IllegalArgumentException("objectName 不能为空");
        }
        Path bucket = rootPath.resolve(safeSegment(bucketName)).normalize();
        Path file = bucket.resolve(Paths.get(objectName).normalize()).normalize();
        // 校验解析结果仍在 rootPath 之内，防止 ../ 路径穿越
        if (!file.startsWith(rootPath)) {
            throw new IllegalArgumentException("非法的对象路径（可能包含路径穿越）: " + objectName);
        }
        return file;
    }

    private String safeSegment(String segment) {
        return (segment == null || segment.isBlank()) ? "default" : segment;
    }

    @Override
    public ObjectMetaResp putObject(PutObjectReq req) {
        Path file = resolvePath(req.getBucketName(), req.getObjectName());
        try (InputStream in = req.getStream()) {
            if (in == null) {
                throw new IllegalArgumentException("上传流不能为空");
            }
            Files.createDirectories(file.getParent());
            Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            return buildMeta(req.getBucketName(), req.getObjectName(), file);
        } catch (IOException e) {
            throw new RuntimeException("本地文件写入失败: " + file, e);
        }
    }

    @Override
    public ObjectMetaResp getObjectMeta(ObjectMetaReq req) {
        Path file = resolvePath(req.getBucketName(), req.getObjectName());
        if (!Files.exists(file) || Files.isDirectory(file)) {
            return null;
        }
        return buildMeta(req.getBucketName(), req.getObjectName(), file);
    }

    @Override
    public Map<String, String> getObjectUrls(Set<String> urls) {
        // 本地存储无需签名：入参为对象可访问地址（可为相对存储路径、根相对或完整 URL），
        // 已可直接访问的地址原样返回（幂等），否则补 endpoint 前缀
        Map<String, String> result = new LinkedHashMap<>();
        for (String url : urls) {
            result.put(url, toAccessUrl(url));
        }
        return result;
    }

    @Override
    public void deleteObject(ObjectMetaReq req) {
        Path file = resolvePath(req.getBucketName(), req.getObjectName());
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new RuntimeException("本地文件删除失败: " + file, e);
        }
    }

    private ObjectMetaResp buildMeta(String bucketName, String objectName, Path file) {
        try {
            long size = Files.size(file);
            Instant modified = Files.getLastModifiedTime(file).toInstant();
            return ObjectMetaResp.builder()
                    .bucketName(bucketName)
                    .objectName(objectName)
                    .contentType(probeContentType(file))
                    .fileSize(size)
                    .eTag(size + "-" + modified.getEpochSecond())
                    .modifyTime(modified)
                    .build();
        } catch (IOException e) {
            throw new RuntimeException("读取本地文件元数据失败: " + file, e);
        }
    }

    private String probeContentType(Path file) {
        try {
            String ct = Files.probeContentType(file);
            return (ct == null) ? "application/octet-stream" : ct;
        } catch (IOException e) {
            return "application/octet-stream";
        }
    }

    /**
     * 将对象地址规范化为可访问 URL：
     * 完整 URL（http/https）或根相对路径（/ 开头）原样返回；相对存储路径（bucketName/objectName）补 endpoint 前缀；
     * endpoint 为空时相对路径以 "/" 开头返回。
     */
    private String toAccessUrl(String url) {
        if (url == null || url.isBlank()) {
            return url;
        }
        if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("/")) {
            return url;
        }
        String base = (endpoint == null || endpoint.isBlank())
                ? StringUtils.EMPTY
                : (endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint);
        return base + "/" + url;
    }
}
