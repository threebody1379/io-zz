package io.zz.sns.external.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * SNS 文章内部事件码。
 */
@Getter
@AllArgsConstructor
public enum ArticleEventCode implements IEventCode {
    ARTICLE_UPSERTED("article-upserted", "SNS文章变更"),
    ;

    private final String eventName;
    private final String desc;
}
