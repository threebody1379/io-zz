package io.zz.infra.oss.event.inner.handler;

import io.zz.infra.oss.event.inner.OssEventCode;
import io.zz.infra.oss.event.inner.payload.OssProviderBucketUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 桶配置变更事件消费。
 * 消费逻辑必须幂等（MQ 可能重复投递）。真正的业务逻辑（如刷新桶缓存）后续在此实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OssProviderBucketHandler {
    private final EventConsumer eventConsumer;

    public void onEvent(Event event, EventConsumer.Context context) {
        OssProviderBucketUpsertedPayload payload = event.normalize(OssProviderBucketUpsertedPayload.class);
        log.info("oss provider bucket upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OssEventCode.OSS_PROVIDER_BUCKET_UPSERTED, this::onEvent, "onEvent@OssProviderBucketHandler");
    }
}
