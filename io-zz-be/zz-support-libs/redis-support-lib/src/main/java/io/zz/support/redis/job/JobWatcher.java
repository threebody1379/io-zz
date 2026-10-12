package io.zz.support.redis.job;


import java.lang.annotation.*;
import java.util.concurrent.TimeUnit;

@Target({ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface JobWatcher {
    /**
     * 任务名称
     */
    String name() default "";

    /**
     * 是否开启分布式锁
     */
    boolean distributedLock() default true;

    long lockWaitTime() default 30;

    long lockLeaseTime() default 120;

    TimeUnit lockTimeUnit() default TimeUnit.SECONDS;

    /**
     * 以下字段从 org.springframework.scheduling.annotation.Scheduled复制
     */
    String cron() default "";


    String zone() default "";


    long fixedRate() default -1;


    String fixedRateString() default "";


    long fixedDelay() default -1;


    String fixedDelayString() default "";


    long initialDelay() default -1;

    String initialDelayString() default "";

    TimeUnit timeUnit() default TimeUnit.MILLISECONDS;

    String scheduler() default "";
}
