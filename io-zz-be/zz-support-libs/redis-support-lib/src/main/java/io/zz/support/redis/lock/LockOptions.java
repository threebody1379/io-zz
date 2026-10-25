package io.zz.support.redis.lock;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Duration;

/**
 * 分布式锁参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LockOptions {

    /**
     * 默认参数：等待 3 秒 + 看门狗续期。
     * <p>
     * 等待时间短是为了避免并发请求占着 Web 线程排队；续期是为了避免业务耗时超过锁租期后锁提前释放。
     */
    public static final LockOptions DEFAULT = LockOptions.builder().build();

    /**
     * 抢锁最长等待时间，{@link Duration#ZERO} 表示不等待、抢不到立刻失败。
     */
    @Builder.Default
    private Duration waitTime = Duration.ofSeconds(3);

    /**
     * 锁租期，{@code null} 表示交给 Redisson 看门狗自动续期（推荐）；指定后到点强制释放。
     */
    private Duration leaseTime;

    /**
     * 不等待，立即尝试一次。
     */
    public static LockOptions noWait() {
        return LockOptions.builder().waitTime(Duration.ZERO).build();
    }

    /**
     * 等待指定时长 + 看门狗续期。
     */
    public static LockOptions waitFor(Duration waitTime) {
        return LockOptions.builder().waitTime(waitTime).build();
    }

    /**
     * 等待指定时长 + 固定租期（不续期）。
     */
    public static LockOptions waitFor(Duration waitTime, Duration leaseTime) {
        return LockOptions.builder().waitTime(waitTime).leaseTime(leaseTime).build();
    }
}
