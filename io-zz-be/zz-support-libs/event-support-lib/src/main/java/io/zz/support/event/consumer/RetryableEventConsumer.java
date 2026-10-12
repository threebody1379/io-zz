package io.zz.support.event.consumer;

import com.google.common.base.Charsets;
import com.google.common.base.Preconditions;
import com.google.common.base.Strings;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Maps;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.event.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;


public class RetryableEventConsumer implements EventConsumer {
    EventConsumer eventConsumer;
    Map<String, RetryEvent> retryContexts = Maps.newConcurrentMap();

    private static final Set<Class<? extends Throwable>> DEFAULT_EXCLUDE_EXCEPTIONS = ImmutableSet.of(BusinessException.class);
    private static final BackoffPolicy DEFAULT_BACKOFFPOLICY = ExponentialBackOffPolicy.builder().build();

    private final Consumer<EventHandledWrapper> exceptionHandler;

    @Builder(builderMethodName = "retryableBuilder")
    public RetryableEventConsumer(EventConsumer eventConsumer, Consumer<RetryContext> consumer) {
        Preconditions.checkNotNull(eventConsumer);
        this.eventConsumer = eventConsumer;
        exceptionHandler = context -> {
            if (Strings.isNullOrEmpty(context.getHandlerKey())) {
                return;
            }
            RetryEvent retryEvent = retryContexts.get(context.getHandlerKey());
            Set<Class<? extends Throwable>> excludeExceptions = retryEvent.getExcludeExceptions();
            if (excludeExceptions.stream().anyMatch(e -> e.isAssignableFrom(context.getException().getClass()))) {
                return;
            }
            Integer currentRetryCount = getRetryCount(context.getConsumeContext());

            Optional<Long> nextRetryMillis = Optional.ofNullable(retryEvent.getBackoffPolicy())
                    .orElse(DEFAULT_BACKOFFPOLICY).getNextRetryMillis(currentRetryCount);
            if (!nextRetryMillis.isPresent()) {
                return;
            }
            LocalDateTime nextTriggerTime = Instant.ofEpochMilli(nextRetryMillis.get()).atZone(ZoneId.systemDefault()).toLocalDateTime();
            consumer.accept(RetryContext.builder()
                    .event(context.getEvent())
                    .retryKey(context.getHandlerKey())
                    .nextTriggerTime(nextTriggerTime)
                    .nextDelayMillis(nextRetryMillis.get())
                    .currentRetryCount(currentRetryCount)
                    .build());
        };
    }

    public Boolean registerHandler(RetryEvent retryEvent) {
        retryContexts.put(retryEvent.getRetryKey(), retryEvent);
        return eventConsumer.registerHandler(EventHandlerContext.builder()
                .eventCode(retryEvent.getEventCode())
                .eventHandler(retryEvent.getEventHandler())
                .name(StringUtils.firstNonBlank(retryEvent.getName(), retryEvent.getRetryKey()))
                .handlerKey(retryEvent.getRetryKey())
                .exceptionHandler(exceptionHandler)
                .build());
    }

    private Integer getRetryCount(EventConsumer.Context context) {
        if (context.getHeaders().containsKey(EventHeaders.RETRY_COUNT)) {
            return Integer.parseInt(new String(context.getHeaders().get(EventHeaders.RETRY_COUNT), Charsets.UTF_8));
        }
        //默认从0开始
        return 0;
    }

    @Override
    public Boolean registerHandler(EventHandlerContext context) {
        return registerHandler(RetryEvent.builder()
                .eventCode(context.getEventCode())
                .eventHandler(context.getEventHandler())
                .name(context.getName())
                .retryKey(context.getHandlerKey())
                .build());
    }

    @Override
    public boolean onEvent(String message, Context context) {
        return eventConsumer.onEvent(message, context);
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RetryContext {
        Event event;
        String retryKey;
        /** 下一次触发的时间 */
        LocalDateTime nextTriggerTime;
        /** 下一次延迟的毫秒数 */
        Long nextDelayMillis;
        /** 当前重试次数 */
        Integer currentRetryCount;

        public Integer getNextRetryCount() {
            return currentRetryCount + 1;
        }
    }

    @Data
    public static class RetryEvent {
        String retryKey;
        String name;
        IEventCode eventCode;
        EventHandler eventHandler;
        Set<Class<? extends Throwable>> excludeExceptions;
        BackoffPolicy backoffPolicy;

        @Builder
        public RetryEvent(String retryKey, String name, IEventCode eventCode, EventHandler eventHandler, Set<Class<? extends Throwable>> excludeExceptions, BackoffPolicy backoffPolicy) {
            Preconditions.checkArgument(StringUtils.isNotBlank(retryKey));
            Preconditions.checkNotNull(eventCode);
            Preconditions.checkNotNull(eventHandler);

            this.retryKey = retryKey;
            this.name = name;
            this.eventCode = eventCode;
            this.eventHandler = eventHandler;
            this.excludeExceptions = Optional.ofNullable(excludeExceptions).orElse(DEFAULT_EXCLUDE_EXCEPTIONS);
            this.backoffPolicy = backoffPolicy;
        }
    }

    interface BackoffPolicy {
        Optional<Long> getNextRetryMillis(int retryCount);
    }

    /**
     * delay task执行的重试策略. 每次都按照上次重试的时间间隔指数增长.
     * 比如第一次1分钟, 第二次2分钟, 第三次4分钟, 第四次8分钟.
     * 参考Spring retry的定义
     * https://github.com/spring-projects/spring-retry/tree/master/src/main/java/org/springframework/retry/backoff
     */

    @NoArgsConstructor
    @Data
    @Builder
    static class ExponentialBackOffPolicy implements BackoffPolicy {
        /**
         * 指数时间. 建议2
         */
        private Double multiplier;
        /**
         * 重试的间隔. 后续会按照这个间隔* multiplier的指数计算间隔时间
         */
        private Long intervalMillis;
        private Long maxIntervalMillis;

        @Builder
        public ExponentialBackOffPolicy(Double multiplier, Long intervalMillis, Long maxIntervalMillis) {
            this.multiplier = Optional.ofNullable(multiplier).orElse(2D);
            this.intervalMillis = Optional.ofNullable(intervalMillis).orElse(TimeUnit.MINUTES.toMillis(1));
            this.maxIntervalMillis = Optional.ofNullable(maxIntervalMillis).orElse(TimeUnit.DAYS.toMillis(2));

            Preconditions.checkArgument(this.multiplier >= 1);
            Preconditions.checkArgument(this.intervalMillis >= TimeUnit.SECONDS.toMillis(10)
                    && this.intervalMillis <= TimeUnit.DAYS.toMillis(1));
            Preconditions.checkArgument(this.maxIntervalMillis >= TimeUnit.MINUTES.toMillis(10)
                    && this.maxIntervalMillis <= TimeUnit.DAYS.toMillis(10));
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
