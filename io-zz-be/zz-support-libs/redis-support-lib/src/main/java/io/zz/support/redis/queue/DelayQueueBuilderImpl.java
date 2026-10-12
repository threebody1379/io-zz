package io.zz.support.redis.queue;

import com.google.common.base.Preconditions;
import com.google.common.collect.Maps;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.redis.config.RedisProperties;
import lombok.Builder;
import org.apache.commons.lang3.tuple.Pair;
import org.redisson.api.RedissonClient;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.IntStream;

public class DelayQueueBuilderImpl implements DelayQueueBuilder {
    private final AppRuntime appRuntime;
    private final RedissonClient redissonClient;
    private final RedisProperties.DelayQueueProperties delayQueueProperties;

    private final Map<String, RedisDelayQueue> delayQueues = Maps.newConcurrentMap();

    @Builder
    public DelayQueueBuilderImpl(AppRuntime appRuntime,
                                 RedisProperties.DelayQueueProperties properties,
                                 RedissonClient redissonClient) {
        this.appRuntime = appRuntime;
        this.redissonClient = redissonClient;
        this.delayQueueProperties = properties;

        List<Pair<Integer, ScheduledThreadPoolExecutor>> executors = IntStream.range(0, properties.getConcurrencyThread())
                .mapToObj(i -> Pair.of(i, createScheduler(i))).toList();
        executors.forEach(e -> {
            e.getValue().scheduleWithFixedDelay(() -> process(e.getKey()), 5, 5, TimeUnit.SECONDS);
        });
    }

    private ScheduledThreadPoolExecutor createScheduler(int schedulerIndex) {
        return new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(Thread.currentThread().getThreadGroup(), r, "io-zz-redis-delay-" + schedulerIndex);
            t.setPriority(Thread.NORM_PRIORITY);
            return t;
        });
    }

    private void process(int schedulerIndex) {
        delayQueues.entrySet().stream()
                .filter(e -> Math.floorMod(e.getValue().hash(), delayQueueProperties.getConcurrencyThread()) == schedulerIndex)
                .flatMap(queueEntry -> queueEntry.getValue().dequeueAndRun().stream())
                .toList();
    }

    @Override
    public DelayQueue build(String queueName, RetryPolicy retryPolicy, BiConsumer<List<DelayTask>, DelayQueue> consumer) {
        Objects.requireNonNull(queueName);
        Preconditions.checkArgument(queueName.length() <= 128);
        Objects.requireNonNull(consumer);
        Preconditions.checkArgument(!delayQueues.containsKey(queueName), "queue already exist");

        RedisDelayQueue queue = RedisDelayQueue.builder()
                .redissonClient(redissonClient)
                .appRuntime(appRuntime)
                .queueName(queueName)
                .consumer(consumer)
                .retryPolicy(retryPolicy)
                .maxFetchSize(delayQueueProperties.getMaxFetchSize())
                .build();

        delayQueues.put(queue.getQueueName(), queue);

        return queue;
    }
}
