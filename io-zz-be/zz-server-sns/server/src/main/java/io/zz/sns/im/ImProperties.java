package io.zz.sns.im;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 内部 IM 配置，前缀 {@code io.zz.sns.im}。
 */
@Data
@Component
@ConfigurationProperties(prefix = ImProperties.PREFIX)
public class ImProperties {

    public static final String PREFIX = "io.zz.sns.im";

    /** 消息保留天数，超期由清理任务分批删除 */
    private int retentionDays = 365;

    /** 离线拉取窗口天数 */
    private int syncDays = 30;

    /** 离线拉取单次最大条数 */
    private int syncCount = 500;

    /** 单文件上传上限（字节） */
    private long maxUploadBytes = 20L * 1024 * 1024;

    /** WebSocket 握手允许的 Origin，包含 * 时不校验 */
    private java.util.List<String> allowedOrigins = java.util.List.of("*");

    /** 允许上传的 MIME 前缀，空列表表示不限制；语音 / 视频走同一套 OssApi 上传 */
    private java.util.List<String> allowedContentTypes = java.util.List.of(
            "image/", "audio/", "video/", "text/", "application/pdf", "application/msword",
            "application/vnd.openxmlformats-", "application/octet-stream");
}
