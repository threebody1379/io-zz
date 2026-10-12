package io.zz.infra.oss.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.zz.support.common.exception.ResultCode;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Set;

/**
 * 对象存储对外契约。
 * 方法签名与 server 端 Controller 保持一致，供其它微服务注入调用。
 * 上传 / 下载 / 预签名等对外接口后续在 server 端落地后在此同步补充。
 */
@HttpExchange("lb://infra-server/oss")
public interface OssApi {
    HttpClient downloadHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /**
     * 字节流上传（JSON 请求体，bytes 由 Jackson 以 base64 序列化）。
     */
    @PostExchange(value = "/byte/upload")
    UploadResp putByteObject(@RequestBody UploadByteReq uploadReq);

    /**
     * 文件上传：server 端为 {@code multipart/form-data}（见 {@code OssController#putFileObject}）。
     * <p>
     * 保留该签名仅用于 server 端落地实现复用，声明式客户端（{@code @HttpExchange}）无法把
     * {@link UploadFileReq} 序列化为 multipart，客户端上传请改走 JSON 形式的
     * {@link #putByteObject}（base64 字节，见 {@code OssClient}）。
     */
    @PostExchange(value = "/file/upload")
    UploadResp putFileObject(UploadFileReq uploadReq);

    /**
     * 批量换取可访问地址（预签名 URL）。
     * <p>
     * 声明式客户端的请求体参数必须显式标注 {@link RequestBody}，否则参数解析阶段会直接抛
     * {@code IllegalStateException: Could not resolve parameter ... No suitable resolver}。
     */
    @PostExchange("/get-urls")
    Map<String, String> getObjectUrls(@RequestBody GetUrlsReq req);

    default byte[] download(String url) {
        String accessUrl = getObjectUrls(GetUrlsReq.builder()
                .urls(Set.of(url))
                .build()).get(url);
        if (accessUrl == null || accessUrl.isBlank()) {
            throw ResultCode.NETWORK_FAILURE.toException("文件不存在或无法生成可访问地址: {}", url);
        }
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(accessUrl))
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<byte[]> response = null;
        try {
            response = downloadHttpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (Exception ex) {
            throw ResultCode.NETWORK_FAILURE.toException("下载文件{}失败", url, ex);
        }
        if (response.statusCode() >= 400) {
            throw ResultCode.NETWORK_FAILURE.toException("下载文件{}失败: code = {}", url, response.statusCode());
        }
        return response.body();

    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadReq {
        /**
         * 桶别名, 为空的时候 找第一个默认的provider的第一个默认bucket
         */
        String bucketAlias;
        /**
         * bucketAlias为空时根据providerType查询, 可为空 不填按照优先级找默认的
         * 如果有了bucketAlias 则该值不生效
         */
        OssProviderType providerType;

        /**
         * 预览如果需要返回 可访问的临时地址
         */
        Boolean needPreviewUrl;
        /**
         * 业务类型（如 avatar / receipt / chat 等，上传方传入）
         */
        String bizType;

        /**
         * 业务单号（业务侧标识，便于追溯）
         */
        String bizNo;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadByteReq extends UploadReq {
        @NotNull(message = "文件byte不能为空")
        byte[] bytes;
        @NotEmpty(message = "文件名不能为空")
        String fileName;
        String contentType;
        Long fileSize;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadFileReq extends UploadReq {
        @JsonIgnore
        @NotNull(message = "文件不能为空")
        MultipartFile file;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadResp {
        String bucketAlias;
        String fileKey;
        String url;
        String previewUrl;
        String md5;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetUrlsReq {
        Set<String> urls;
    }

    @Getter
    @AllArgsConstructor
    enum OssProviderType {
        LOCAL("本地文件"),
        MIN_IO("MIN_IO存储"),
        ALI_OSS("阿里OSS"),
        ;

        private final String desc;
    }
}
