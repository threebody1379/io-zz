package io.zz.support.redis.limiter;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.toolkit.RateLimitRule;
import lombok.Builder;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;

import java.time.Duration;

public class RateLimiterImpl implements RateLimiter {

    private final RedissonClient redissonClient;
    private final AppRuntime appRuntime;
    private final String prefix;
    private final RateLimitRule rateLimitRule;

    @Builder
    public RateLimiterImpl(RedissonClient redissonClient, AppRuntime appRuntime, String prefix, RateLimitRule rateLimitRule) {
        this.redissonClient = redissonClient;
        this.appRuntime = appRuntime;
        this.prefix = prefix;
        this.rateLimitRule = rateLimitRule;
    }

    @Override
    public boolean tryAcquire(Object value, Integer step) {
        String key = buildKey(value);
        RRateLimiter rateLimiter = redissonClient.getRateLimiter(key);
        rateLimiter.trySetRate(RateType.OVERALL, rateLimitRule.getPermit(),
                Duration.of(rateLimitRule.getInterval(), rateLimitRule.getTimeUnit()));

        return rateLimiter.tryAcquire(step);
    }

    @Override
    public void release(Object value, Integer step) {
        String key = buildKey(value);
        RRateLimiter rateLimiter = redissonClient.getRateLimiter(key);
        rateLimiter.release(step);
    }

    private String buildKey(Object value) {
        return appRuntime.buildPrefixKey("support:limiter", prefix, value);
    }
}
