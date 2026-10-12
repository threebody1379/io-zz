package io.zz.support.redis.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import static io.zz.support.redis.config.RedisProperties.PREFIX;

@ConfigurationProperties(prefix = PREFIX)
@Data
public class RedisProperties {
    public static final String PREFIX = "io.zz.support.redis";

    /**
     * 框架总开关，默认开启
     */
    private boolean enabled = true;

    private DelayQueueProperties delayQueueProperties= new DelayQueueProperties();

    @Data
    public static class DelayQueueProperties {
        boolean enabled = true;
        int concurrencyThread = 2;
        /**
         * 单次交给 consumer 的批量大小（见 {@code DelayQueueBuilder#build} 说明）。
         * 批量消费时若其中一条失败且开启 retry，整批都会重试，故默认 1。
         */
        int maxFetchSize = 1;
    }
}
