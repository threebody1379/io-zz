package io.zz.sns.external.event.inner.payload;

import io.zz.sns.external.service.ArticleService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 文章变更事件体；草稿保存与发布结果回写都走这里，便于消费方做状态流转统计。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArticleUpsertedPayload implements Serializable {
    private ArticleService.ArticleDTO newValue;
    private ArticleService.ArticleDTO oldValue;
}
