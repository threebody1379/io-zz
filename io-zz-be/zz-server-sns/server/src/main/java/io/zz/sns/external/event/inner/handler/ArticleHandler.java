package io.zz.sns.external.event.inner.handler;

import io.zz.sns.external.event.inner.ArticleEventCode;
import io.zz.sns.external.event.inner.payload.ArticleUpsertedPayload;
import io.zz.sns.external.service.ArticleService;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 文章变更事件消费（幂等，只记录标识与新状态，不打印正文）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArticleHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        ArticleUpsertedPayload payload = event.normalize(ArticleUpsertedPayload.class);
        ArticleService.ArticleDTO newValue = payload.getNewValue();
        log.info("sns article upserted: id={}, status={}",
                newValue == null ? null : newValue.getId(),
                newValue == null ? null : newValue.getStatus());
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(ArticleEventCode.ARTICLE_UPSERTED, this::onEvent, "onEvent@ArticleHandler");
    }
}
