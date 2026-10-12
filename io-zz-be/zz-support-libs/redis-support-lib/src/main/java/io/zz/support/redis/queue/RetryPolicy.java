package io.zz.support.redis.queue;

import com.google.common.base.Preconditions;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

public interface RetryPolicy {
    RetryPolicy NO_RETRY = retryCount -> Optional.empty();

    Optional<Long> getNextRetryMillis(int retryCount);

    /**
     * delay task执行的重试策略. 每次都按照上次重试的时间间隔指数增长.
     * 比如第一次1分钟, 第二次2分钟, 第三次4分钟, 第四次8分钟.
     * 参考Spring retry的定义
     * https://github.com/spring-projects/spring-retry/tree/master/src/main/java/org/springframework/retry/backoff
     */
    @NoArgsConstructor
    @Data
    @Builder
    final class ExponentialBackOffPolicy implements RetryPolicy {
        /**
         * 指数时间. 建议2
         */
        @NonNull
        private Double multiplier;
        /**
         * 重试的间隔. 后续会按照这个间隔* multiplier的指数计算间隔时间
         */
        @NonNull
        private Long intervalMillis;
        private Long maxIntervalMillis;

        @Builder
        public ExponentialBackOffPolicy(@NonNull Double multiplier, @NonNull Long intervalMillis, Long maxIntervalMillis) {
            Preconditions.checkArgument(multiplier >= 1);
            Preconditions.checkArgument(intervalMillis >= TimeUnit.SECONDS.toMillis(10));
            Preconditions.checkArgument(intervalMillis <= TimeUnit.DAYS.toMillis(1));

            if (maxIntervalMillis != null) {
                Preconditions.checkArgument(maxIntervalMillis <= TimeUnit.DAYS.toMillis(2));
                Preconditions.checkArgument(maxIntervalMillis > TimeUnit.MINUTES.toMillis(1));
            }

            this.multiplier = multiplier;
            this.intervalMillis = intervalMillis;
            this.maxIntervalMillis = Optional.ofNullable(maxIntervalMillis).orElse(TimeUnit.DAYS.toMillis(2));
        }

        public Optional<Long> getNextRetryMillis(int retryCount) {
            Long interval = (long) (intervalMillis * Math.pow(multiplier, retryCount));
            if (interval > maxIntervalMillis) {
                return Optional.empty();
            }
            return Optional.of(interval);
        }
    }
}
