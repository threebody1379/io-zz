package io.zz.support.redis.limiter;

public interface RateLimiter {

    boolean tryAcquire(Object value, Integer step);

    default boolean tryAcquire(Object value) {
        return tryAcquire(value, 1);
    }

    void release(Object value, Integer step);

    default void release(Object value) {
        release(value, 1);
    }
}
