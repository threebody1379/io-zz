package io.zz.support.event.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = EventProperties.PREFIX)
@Data
public class EventProperties {

    public static final String PREFIX = "io.zz.support.event";

    /**
     * 事件框架总开关，默认开启
     */
    private boolean enabled = true;

    /**
     * 事件提供方
     * <ul>
     *     <li>LOCAL：本地直投，不依赖 RocketMQ，用于本地开发环境</li>
     *     <li>ROCKETMQ：通过 RocketMQ 收发，用于联调/生产环境</li>
     * </ul>
     */
    private EventSupplier eventSupplier = EventSupplier.LOCAL;

    /**
     * ROCKETMQ 模式下默认的发送 topic（事件未显式指定 topic 时使用）
     */
    private String defaultTopic = "EVENT_TOPIC";

    /**
     * 失败重试消息使用的 topic（LOCAL 模式下仅为占位）
     */
    private String retryTopic = "RETRY_TOPIC";

    private ConsumerProperties consumer;

    private ProducerProperties producer;

    public enum EventSupplier {
        ROCKETMQ,
        LOCAL
    }

    @Data
    public static class ConsumerProperties {
        private boolean enabled = true;
        private boolean logEnabled = true;
        private Long logElapsedThreshold = 3L;
        private Long maxAllowElapsedMillis = 10_000L;
    }

    @Data
    public static class ProducerProperties {
        private boolean enabled = true;
        private boolean logEnabled = true;
        private Long logElapsedThreshold;
    }
}
