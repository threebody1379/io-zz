package io.zz.support.event.consumer;

import com.google.common.base.Preconditions;
import com.google.common.collect.ImmutableMap;
import io.zz.support.event.EventCode;
import io.zz.support.event.EventHeaders;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.event.producer.RocketMQEventProducer;
import lombok.Builder;

import java.util.Optional;


public class RocketRetryableEventConsumer extends RetryableEventConsumer {

    private static final BackoffPolicy DEFAULT_ROCKET_BACKOFF_POLICY = RocketRetryLevelBackofPolicy.builder().build();

    @Builder
    public RocketRetryableEventConsumer(EventProducer eventProducer, EventConsumer eventConsumer, String retryTopic) {
        super(eventConsumer, retryContext -> {
            /** 从1分钟开始起跳 https://rocketmq.apache.org/zh/docs/4.x/producer/04message3 */
            int delayLevel = retryContext.getCurrentRetryCount() + 5;

            String eventCode = retryContext.getEvent().getEventCode();
            eventProducer.send(EventCode.of(eventCode),
                    retryContext.getEvent().getData(),
                    EventProducer.Context.builder()
                            .headers(ImmutableMap.of(EventHeaders.TRIGGER_HANDLER_KEYS, retryContext.getRetryKey(),
                                    EventHeaders.RETRY_COUNT, retryContext.getNextRetryCount() + ""))
                            .meta(RocketMQEventProducer.RocketMQMessageMeta.builder()
                                    .delayLevel(delayLevel)
                                    .topic(retryTopic)
                                    .build())
                            .build());
        });
        Preconditions.checkNotNull(retryTopic);
        Preconditions.checkNotNull(eventProducer);
    }

    @Override
    public Boolean registerHandler(RetryEvent retryEvent) {
        retryEvent.setBackoffPolicy(Optional.ofNullable(retryEvent.getBackoffPolicy()).orElse(DEFAULT_ROCKET_BACKOFF_POLICY));
        return super.registerHandler(retryEvent);
    }

    public static class RocketRetryLevelBackofPolicy implements BackoffPolicy {

        Integer maxRetryCount;

        @Builder
        public RocketRetryLevelBackofPolicy(Integer maxRetryCount) {
            this.maxRetryCount = Optional.ofNullable(maxRetryCount).orElse(20);
        }

        @Override
        public Optional<Long> getNextRetryMillis(int retryCount) {
            if (retryCount >= maxRetryCount) {
                return Optional.empty();
            }
            //这了随便返回一个, 只要没超过最大次数都执行下一次
            return Optional.of(Long.MAX_VALUE);
        }
    }
}
