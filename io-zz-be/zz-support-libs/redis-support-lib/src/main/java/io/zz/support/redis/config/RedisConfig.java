package io.zz.support.redis.config;

import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.redis.RedisIdWorker;
import io.zz.support.redis.coordinate.EntityCoordinate;
import io.zz.support.redis.coordinate.EntityCoordinateImpl;
import io.zz.support.redis.job.JobWatcherAnnotationProcessor;
import io.zz.support.redis.job.JobWatcherAop;
import io.zz.support.redis.limiter.RateLimiterBuilder;
import io.zz.support.redis.lock.DistributedLock;
import io.zz.support.redis.lock.DistributedLockImpl;
import io.zz.support.redis.queue.DelayQueueBuilder;
import io.zz.support.redis.queue.DelayQueueBuilderImpl;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.redisson.spring.starter.RedissonAutoConfigurationV2;
import org.redisson.spring.starter.RedissonAutoConfigurationV4;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * redis-support-lib 自动装配：{@code @JobWatcher} 任务调度 + 分布式锁 + 任务日志上报。
 */
@AutoConfiguration(after = {AppRuntime.class, RedissonAutoConfigurationV2.class, RedissonAutoConfigurationV4.class})
@EnableConfigurationProperties(RedisProperties.class)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = RedisProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisConfig {

    /**
     * 让 {@code @JobWatcher} 上的 cron / fixedRate / fixedDelay 等调度字段生效。
     * <p>
     * 必须是 {@code static}：BeanPostProcessor 需要在普通 Bean 实例化之前注册，
     * 否则容器会提前创建本配置类并给出 "is not eligible for getting processed by all BeanPostProcessors" 告警。
     */
    @Bean
    public static JobWatcherAnnotationProcessor jobWatcherAnnotationProcessor() {
        return new JobWatcherAnnotationProcessor();
    }

    @Bean
    @ConditionalOnBean(RedissonClient.class)
    public RedisIdWorker redisIdWorker(ObjectProvider<RedissonClient> redissonClientProvider,
                                       ObjectProvider<AppRuntime> appRuntimeProvider) {
        return new RedisIdWorker(redissonClientProvider.getIfAvailable(), appRuntimeProvider.getIfAvailable());
    }

    /**
     * {@code @JobWatcher} 切面：按需加锁执行任务，并把执行结果上报为任务日志。
     * <p>
     * 依赖全部通过 {@link ObjectProvider} 获取，缺失时降级而不阻塞启动：
     * <ul>
     *     <li>{@link JobLogClient} 缺失（未启用 cloud 批量上报）时切面跳过上报，不影响任务执行；</li>
     *     <li>{@link AppRuntime} 缺失时锁 key 退化为 {@code job:任务名}；</li>
     *     <li>{@link RedissonClient} 缺失时，仅需要分布式锁的任务会在运行时明确报错。</li>
     * </ul>
     */
    @Bean
    @ConditionalOnMissingBean
    public JobWatcherAop jobWatcherAop(ObjectProvider<JobLogClient> jobLogClientObjectProvider,
                                       ObjectProvider<AppRuntime> appRuntimeProvider,
                                       ObjectProvider<RedissonClient> redissonClientProvider) {
        return JobWatcherAop.builder()
                .jobLogClient(jobLogClientObjectProvider.getIfAvailable())
                .appRuntime(appRuntimeProvider.getIfAvailable())
                .redissonClient(redissonClientProvider.getIfAvailable())
                .build();
    }

    /**
     * 延迟队列工厂：持有 {@link RedissonClient}，并按 {@code concurrencyThread} 启动轮询线程，
     * 到点后回调各队列的 consumer。仅当容器中存在 {@link RedissonClient} 时才装配
     * （{@code redisson-spring-boot-starter} 会自动提供）。
     */
    @Bean
    @ConditionalOnBean(RedissonClient.class)
    public DelayQueueBuilder delayQueueBuilder(ObjectProvider<AppRuntime> appRuntimeProvider,
                                               RedisProperties redisProperties,
                                               RedissonClient redissonClient) {
        return DelayQueueBuilderImpl.builder()
                .appRuntime(appRuntimeProvider.getIfAvailable())
                .properties(redisProperties.getDelayQueueProperties())
                .redissonClient(redissonClient)
                .build();
    }

    /**
     * 全局实体协调客户端：基于 Redisson {@link org.redisson.api.RTopic} 跨服务/节点广播实体变更事件，
     * 供各服务按需清理本地缓存。仅当容器中存在 {@link RedissonClient} 时装配。
     */
    @Bean
    @ConditionalOnBean(RedissonClient.class)
    @ConditionalOnMissingBean
    public EntityCoordinate entityCoordinate(ObjectProvider<AppRuntime> appRuntimeProvider,
                                             RedissonClient redissonClient) {
        return EntityCoordinateImpl.builder()
                .appRuntime(appRuntimeProvider.getIfAvailable())
                .redissonClient(redissonClient)
                .build();
    }


    @Bean
    @ConditionalOnBean(RedissonClient.class)
    @ConditionalOnMissingBean
    public RateLimiterBuilder rateLimiterBuilder(ObjectProvider<AppRuntime> appRuntimeProvider,
                                                 RedissonClient redissonClient) {
        return RateLimiterBuilder.builder()
                .appRuntime(appRuntimeProvider.getIfAvailable())
                .redissonClient(redissonClient)
                .build();
    }

    /**
     * 分布式锁模板：业务侧只需 {@code distributedLock.execute("场景", 业务键, () -> ...)}，
     * 加锁 / 续期 / 释放 / 异常转换都由模板统一处理。仅当容器中存在 {@link RedissonClient} 时装配。
     */
    @Bean
    @ConditionalOnBean(RedissonClient.class)
    @ConditionalOnMissingBean
    public DistributedLock distributedLock(ObjectProvider<AppRuntime> appRuntimeProvider,
                                           RedissonClient redissonClient) {
        return DistributedLockImpl.builder()
                .appRuntime(appRuntimeProvider.getIfAvailable())
                .redissonClient(redissonClient)
                .build();
    }

}
