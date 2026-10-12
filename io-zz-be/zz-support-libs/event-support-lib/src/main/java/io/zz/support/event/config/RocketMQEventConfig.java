package io.zz.support.event.config;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.event.consumer.DefaultRocketMQListener;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.event.producer.RocketMQEventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 事件框架自动装配（ROCKETMQ 模式）。
 * <p>
 * 通过 {@link EventProducer} 发送到 RocketMQ，需引入 {@code rocketmq-spring-boot-starter}
 * 并配置 {@code rocketmq.name-server}（如本地 {@code 127.0.0.1:9876}，对应 ENV.md 中
 * podman 启动的 namesrv）。
 * <p>
 * 注意：该配置类使用字符串形式的 {@link ConditionalOnClass}，避免在未引入
 * rocketmq-spring-boot-starter 的 LOCAL 模式下触发类反射异常。
 */
@AutoConfiguration
@AutoConfigureAfter(name = "org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration")
@EnableConfigurationProperties(EventProperties.class)
@RequiredArgsConstructor
@ConditionalOnClass(name = "org.apache.rocketmq.spring.core.RocketMQTemplate")
@ConditionalOnProperty(prefix = EventProperties.PREFIX, name = "event-supplier", havingValue = "ROCKETMQ")
public class RocketMQEventConfig {

    final EventProperties eventProperties;

    /**
     * ROCKETMQ 模式：通过 {@link RocketMQTemplate} 发送事件。
     */
    @Bean
    @ConditionalOnBean(RocketMQTemplate.class)
    public EventProducer<RocketMQEventProducer.RocketMQMessageMeta> rocketMQEventProducer(
            RocketMQTemplate rocketMQTemplate, AppRuntime appRuntime) {
        return new RocketMQEventProducer(rocketMQTemplate,
                appRuntime,
                EventProducer.Context.<RocketMQEventProducer.RocketMQMessageMeta>builder()
                        .meta(RocketMQEventProducer.RocketMQMessageMeta.builder()
                                .topic(eventProperties.getDefaultTopic())
                                .build())
                        .build(),
                null);
    }

    /**
     * ROCKETMQ 模式：默认 RocketMQ 监听器，供业务侧继承或直接注入复用。
     */
    @Bean
    @ConditionalOnMissingBean
    public DefaultRocketMQListener defaultRocketMQListener(EventConsumer eventConsumer) {
        return DefaultRocketMQListener.builder()
                .eventConsumer(eventConsumer)
                .build();
    }
}
