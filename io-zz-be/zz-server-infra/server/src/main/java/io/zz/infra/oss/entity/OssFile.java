package io.zz.infra.oss.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * 对象存储文件元数据（上传完成后登记，含分片上传中的中间状态）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "oss_file", autoResultMap = true)
public class OssFile extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 对象唯一 key（object key，即 provider + bucket 下的存储路径）
     */
    private String fileKey;

    /**
     * 所属服务商 id（oss_provider.id）
     */
    private Long providerId;

    /**
     * 所属桶 id（oss_provider_bucket.id）
     */
    private Long bucketId;

    /**
     * 原始文件名
     */
    private String name;

    /**
     * 文件后缀（小写，不含点）
     */
    private String suffix;

    /**
     * 文件分类
     */
    private FileType fileType;

    /**
     * MIME 类型
     */
    private String mime;

    /**
     * 文件大小（字节）
     */
    private Long size;

    /**
     * 文件内容 MD5（32 位十六进制）
     */
    private String md5;

    /**
     * 访问 URL（完整可访问地址，私有桶为带签名的临时地址或可换取地址）
     */
    private String url;

    /**
     * 业务类型（如 avatar / receipt / chat 等，上传方传入）
     */
    private String bizType;

    /**
     * 业务单号（业务侧标识，便于追溯）
     */
    private String bizNo;

    /**
     * 上传完成时间
     */
    private LocalDateTime uploadTime;

    /**
     * 文件分类：suffixes 为归属本分类的文件后缀（小写，不含点）。
     */
    @Getter
    @AllArgsConstructor
    public enum FileType {
        IMG("图片", Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "ico", "avif")),
        VIDEO("视频", Set.of("mp4", "mov", "avi", "wmv", "flv", "mkv", "webm", "m3u8")),
        DOC("文档", Set.of("doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md")),
        PDF("PDF", Set.of("pdf")),
        AUDIO("音频", Set.of("mp3", "wav", "aac", "flac", "ogg", "m4a")),
        OTHER("其他", Set.of()),
        ;

        private final String desc;
        private final Set<String> suffixes;

        /**
         * 按文件后缀（小写，不含点）判断所属分类；空/未知后缀返回 OTHER。
         */
        public static FileType of(String suffix) {
            if (suffix == null || suffix.isBlank()) {
                return OTHER;
            }
            String lower = suffix.toLowerCase(Locale.ROOT);
            for (FileType type : values()) {
                if (type.suffixes.contains(lower)) {
                    return type;
                }
            }
            return OTHER;
        }
    }
}
