package io.zz.support.redis.limiter;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.toolkit.RateLimitRule;
import lombok.Builder;
import org.redisson.api.RedissonClient;

public class RateLimiterBuilder {

    private final RedissonClient redissonClient;
    private final AppRuntime appRuntime;

    @Builder
    public RateLimiterBuilder(RedissonClient redissonClient, AppRuntime appRuntime) {
        this.redissonClient = redissonClient;
        this.appRuntime = appRuntime;
    }

    public RateLimiter build(String prefix, RateLimitRule rule) {
        if (rule == null) {
            return null;
        }
        Zssert.checkStringNotEmpty(prefix, "前缀不能为空");

        return RateLimiterImpl.builder()
                .redissonClient(redissonClient)
                .appRuntime(appRuntime)
                .prefix(prefix)
                .rateLimitRule(rule)
                .build();
    }
}
