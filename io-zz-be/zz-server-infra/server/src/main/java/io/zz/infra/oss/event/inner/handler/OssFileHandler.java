package io.zz.infra.oss.event.inner.handler;

import io.zz.infra.oss.event.inner.OssEventCode;
import io.zz.infra.oss.event.inner.payload.OssFileUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 文件变更事件消费。
 * 消费逻辑必须幂等（MQ 可能重复投递）。真正的业务逻辑（如缩略图生成、内容审核、通知下游）后续在此实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OssFileHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        OssFileUpsertedPayload payload = event.normalize(OssFileUpsertedPayload.class);
        log.info("oss file upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OssEventCode.OSS_FILE_UPSERTED, this::onEvent, "onEvent@OssFileHandler");
    }
}
