package io.zz.sns.external.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 文章内容：本地草稿与平台发布结果的统一载体。
 * <p>
 * 平台文章 ID 草稿期为空（数据库允许多个 NULL）；发布成功后回写。
 * 正文格式由 contentType 区分；小红书图片 / 话题、微信 digest / media_id 等平台差异放基类 ext。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_article", autoResultMap = true)
public class Article extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Account.Platform platform;

    /** 所属账号 sns_external_account.id */
    private Long accountId;

    /** 平台文章 / 笔记 ID，草稿期为空 */
    private String platformArticleId;

    private ContentType contentType;

    private String title;

    /** 正文（HTML / Markdown / 纯文本 / 小红书结构化 JSON 字符串） */
    private String content;

    private String coverUrl;

    private ArticleStatus status;

    private LocalDateTime publishTime;

    /** 发布失败原因（对外展示用，写库前脱敏） */
    private String publishError;

    @Getter
    @AllArgsConstructor
    public enum ContentType {
        HTML("HTML 富文本"),
        MARKDOWN("Markdown"),
        TEXT("纯文本"),
        XHS_STRUCTURED("小红书结构化笔记"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum ArticleStatus {
        DRAFT("草稿"),
        PUBLISHING("发布中"),
        PUBLISHED("已发布"),
        PUBLISH_FAILED("发布失败"),
        ;

        private final String desc;
    }
}
