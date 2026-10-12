package io.zz.support.common.cloud;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 对象存储客户端契约（跨服务调用 infra-server 的上传 / 签名能力）。
 * <p>
 * 请求 / 响应结构参考 {@code io.zz.infra.oss.api.OssApi}，但作为独立契约放在
 * common-support-lib，避免业务服务强依赖 infra-api。
 * <p>
 * {@link #putByteObject} 的底层 transport（{@link OssConsumer}）以 {@code application/json} 请求体
 * （byte[] 由 Jackson 以 base64 序列化）打到 {@code lb://infra-server/oss/byte/upload}，与服务端
 * {@code OssApi#putByteObject(UploadByteReq)} 对齐。
 * <p>
 * 调用方只需关心文件本身与业务归属：{@code bytes} / {@code fileName} / {@code contentType} /
 * {@code fileSize} / {@code bizType} / {@code bizNo}。
 * 桶（bucketAlias）由 cloud-support-lib 的 {@code CloudProperties.endpoints.oss.config.bucket}
 * 注入（默认空，由服务端按默认策略选桶），{@code needPreviewUrl} 固定为 false、{@code providerType} 不传，
 * 均由底层 transport 统一处理，调用方无需设置。
 */
public interface OssClient {

    /**
     * 流式上传对象，返回落库后的文件信息（含 fileKey / 可访问 url 等）。
     */
    UploadResp putByteObject(UploadStreamReq req);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadReq {
        /**
         * 业务类型（如 avatar / receipt / chat）
         */
        String bizType;
        /**
         * 业务单号，便于追溯
         */
        String bizNo;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadStreamReq extends UploadReq {
        /**
         * 文件字节（与 OssApi.UploadByteReq.bytes 对齐，由 Jackson 以 base64 序列化发往 /byte/upload）
         */
        byte[] bytes;
        /**
         * 文件名（含后缀）
         */
        String fileName;
        /**
         * 内容类型
         */
        String contentType;
        /**
         * 文件大小（字节），不传则由 transport 按字节长度补
         */
        Long fileSize;
    }

    /**
     * 实际发往 infra-server /byte/upload 的 JSON 请求体，字段与 {@code OssApi.UploadByteReq} 对齐。
     * byte[] 由 Jackson 以 base64 序列化。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadBody {
        byte[] bytes;
        String fileName;
        String contentType;
        Long fileSize;
        String bucketAlias;
        Boolean needPreviewUrl;
        String bizType;
        String bizNo;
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

    /**
     * 底层传输：实际把流与元数据发往 infra-server。
     * 由 cloud-support-lib 的 CloudConfig 注入（restClient 打到 oss/stream/upload）。
     */
    interface OssConsumer {
        UploadResp putStream(UploadStreamReq req);
    }
}
