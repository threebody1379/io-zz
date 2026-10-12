package io.zz.support.event.config;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.event.consumer.*;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.event.producer.LocalEventProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 事件框架自动装配（LOCAL 模式，默认）。
 * <p>
 * LOCAL 模式下 {@link LocalEventProducer} 将消息本地直投 {@link EventConsumer}，不依赖 RocketMQ，
 * 适配本地开发环境。
 * <p>
 * ROCKETMQ 模式见 {@link RocketMQEventConfig}。
 */
@AutoConfiguration(after = AppRuntime.class)
@EnableConfigurationProperties(EventProperties.class)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = EventProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
public class EventConfig {

    final EventProperties eventProperties;

    @Bean
    @ConditionalOnMissingBean
    public EventHandlerRepository eventHandlerRepository(AppRuntime appRuntime) {
        EventProperties.ConsumerProperties consumer = eventProperties.getConsumer();
        return EventHandlerRepository.builder()
                .appRuntime(appRuntime)
                .logEnabled(consumer == null ? null : consumer.isLogEnabled())
                .logElapsedThreshold(consumer == null ? null : consumer.getLogElapsedThreshold())
                .maxAllowElapsedMillis(consumer == null ? null : consumer.getMaxAllowElapsedMillis())
                .build();
    }

    /**
     * LOCAL 模式（默认）：消息本地直投 {@link EventConsumer}，不依赖 RocketMQ。
     */
    @Bean
    @ConditionalOnProperty(prefix = EventProperties.PREFIX, name = "event-supplier",
            havingValue = "LOCAL", matchIfMissing = true)
    public EventProducer<LocalEventProducer.LocalMessageMeta> eventProducer(
            EventConsumer eventConsumer, AppRuntime appRuntime) {
        return new LocalEventProducer(eventConsumer, appRuntime, null);
    }

    /**
     * 默认事件消费者。标注 {@link Primary}：{@link RetryableEventConsumer} 同样实现
     * {@link EventConsumer}，不标记会导致所有按 {@link EventConsumer} 类型注入的节点歧义。
     */
    @Bean
    @Primary
    @ConditionalOnMissingBean
    public EventConsumer eventConsumer(EventHandlerRepository eventHandlerRepository) {
        return DefaultEventConsumer.builder()
                .handlerRepository(eventHandlerRepository)
                .build();
    }

    /**
     * 失败重试消费者：处理失败后按退避策略重新投递
     * （LOCAL 模式下本地重投，ROCKETMQ 模式下发回重试 topic）。
     */
    @Bean
    @ConditionalOnMissingBean(RetryableEventConsumer.class)
    public RetryableEventConsumer retryEventConsumer(EventProducer eventProducer, EventConsumer eventConsumer) {
        return RocketRetryableEventConsumer.builder()
                .eventProducer(eventProducer)
                .eventConsumer(eventConsumer)
                .retryTopic(eventProperties.getRetryTopic())
                .build();
    }
}
