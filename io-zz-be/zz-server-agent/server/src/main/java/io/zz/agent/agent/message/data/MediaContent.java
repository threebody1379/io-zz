package io.zz.agent.agent.message.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Locale;

/**
 * 多模态消息体：承载若干分片引用（图片 / 音频 / 视频 / 文件）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MediaContent implements IMessageContent {

    private List<MediaItem> media;

    /**
     * 多模态分片：与 Spring AI 的 {@code org.springframework.ai.content.Media} 对齐，
     * <b>只存引用</b>（url / fileId），二进制一律不入库；喂模型时用 {@link #url} 构造
     * {@code Media(MimeType, URI)}。
     */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MediaItem {

        /**
         * 分片类型，由 {@link #mimeType} 推导，调用方无需传
         */
        private Type type;

        /**
         * MIME 类型，如 {@code image/png}
         */
        private String mimeType;

        /**
         * 可访问地址（对象存储 / CDN）
         */
        private String url;

        /**
         * 对象存储文件 id
         */
        private String fileId;

        /**
         * 原始文件名
         */
        private String name;

        /**
         * 字节数
         */
        private Long size;

        /**
         * 按 mimeType 推导分片类型：{@code image/} → IMAGE，{@code audio/} → AUDIO，
         * {@code video/} → VIDEO，其余（含空）→ FILE。
         */
        public static Type typeOf(String mimeType) {
            if (mimeType == null) {
                return Type.FILE;
            }
            String lower = mimeType.toLowerCase(Locale.ROOT);
            if (lower.startsWith("image/")) {
                return Type.IMAGE;
            }
            if (lower.startsWith("audio/")) {
                return Type.AUDIO;
            }
            if (lower.startsWith("video/")) {
                return Type.VIDEO;
            }
            return Type.FILE;
        }

        /**
         * 分片类型。
         */
        @Getter
        @AllArgsConstructor
        public enum Type {
            IMAGE("图片"),
            AUDIO("音频"),
            VIDEO("视频"),
            FILE("文件"),
            ;

            private final String desc;
        }
    }
}
