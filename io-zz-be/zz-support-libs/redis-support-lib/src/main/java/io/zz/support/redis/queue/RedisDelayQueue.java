package io.zz.support.redis.queue;

import com.google.common.collect.Lists;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.json.JsonUtil;
import lombok.Builder;
import lombok.Getter;
import org.redisson.api.RBucket;
import org.redisson.api.RDelayedQueue;
import org.redisson.api.RQueue;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

public class RedisDelayQueue implements DelayQueue {
    @Getter
    private final String queueName;
    private final BiConsumer<List<DelayTask>, DelayQueue> consumer;

    private final RetryPolicy retryPolicy;

    private final RedissonClient redissonClient;
    private final RQueue<String> queue;
    private final RDelayedQueue<String> delayedQueue;
    /**
     * 单次 {@link #dequeueAndRun()} 从就绪队列最多拉取的任务数（避免一次 tick 拉爆内存）。
     */
    private static final int PULL_BATCH_SIZE = 100;
    /**
     * 交给 consumer 的批量大小。见 {@link DelayQueueBuilder#build(String, RetryPolicy, BiConsumer)} 的说明：
     * 批量消费时若其中一条失败且开启 retry，整批都会重试，故默认 1。
     */
    private final int maxFetchSize;

    @Builder
    public RedisDelayQueue(String queueName,
                           BiConsumer<List<DelayTask>, DelayQueue> consumer,
                           RetryPolicy retryPolicy,
                           RedissonClient redissonClient,
                           AppRuntime appRuntime,
                           int maxFetchSize) {
        this.redissonClient = redissonClient;
        this.queueName = queueName;
        this.consumer = consumer;
        this.retryPolicy = retryPolicy;
        this.maxFetchSize = maxFetchSize > 0 ? maxFetchSize : 1;
        this.queue = redissonClient.getQueue(appRuntime.buildPrefixKey("support", "queue", "delay", queueName));
        this.delayedQueue = redissonClient.getDelayedQueue(queue);
    }

    /**
     * taskId 用于延迟
     * 数据存放在 bucket string中
     */
    @Override
    public String enqueue(DelayTask delayTask) {
        delayedQueue.offer(delayTask.getTaskId(), delayTask.getDelayMillis(), TimeUnit.MILLISECONDS);
        RBucket<String> bucket = redissonClient.getBucket(delayTask.getTaskId());
        bucket.set(JsonUtil.toJsonString(delayTask), Duration.ofMillis(delayTask.getDelayMillis() * 10));
        return delayTask.getTaskId();
    }

    @Override
    public boolean remove(String ticket) {
        delayedQueue.remove(ticket);
        redissonClient.getBucket(ticket).delete();
        return false;
    }

    /**
     * 出队并执行的策略：按就绪顺序（score=到期时间）批量拉取，交给 consumer 处理，处理完成后删除任务体。
     * <p>与基于 ZSet score 的参考实现语义一致，只是底层用 Redisson 的 {@link RDelayedQueue}：
     * 到期的 taskId 会被 Redisson 转移服务转入 {@link #queue}，{@code poll()} 即"按 score 拉取就绪项并移除"。
     * 任务体存于以 taskId 为 key 的 bucket 中，故处理完成后删除的是 bucket 而非队列条目。
     */
    protected List<DelayTask> dequeueAndRun() {
        // 1. 从就绪队列批量拉取 taskId（Redisson 到点已把 taskId 转入 queue）
        List<String> taskIds = new ArrayList<>(maxFetchSize);
        String taskId;
        while (taskIds.size() < PULL_BATCH_SIZE && (taskId = queue.poll()) != null) {
            taskIds.add(taskId);
        }
        if (taskIds.isEmpty()) {
            return List.of();
        }

        // 2. 读取任务体
        Map<String, String> payloads = redissonClient.getBuckets().get(taskIds.toArray(String[]::new));
        List<DelayTask> tasks = taskIds.stream()
                .map(payloads::get)
                .filter(Objects::nonNull)
                .map(json -> JsonUtil.toObject(json, DelayTask.class))
                .collect(Collectors.toList());
        if (tasks.isEmpty()) {
            return List.of();
        }

        // 3. 按 maxFetchSize 分批交给 consumer 处理
        List<List<DelayTask>> partitions = Lists.partition(tasks, maxFetchSize);
        return partitions.stream()
                .flatMap(batch -> processBatch(batch).stream())
                .collect(Collectors.toList());
    }

    /**
     * 处理一批任务：调用 consumer；异常且开启 retry 时把失败任务克隆后重新入队（递增 retryCount、重算延迟）；
     * 处理完成（成功或不再重试）后删除任务体。被重新入队的任务体已在 {@link #enqueue} 中覆盖，保留不删。
     * <p>FIXME: 若 consumer 为异步消费，方法返回时任务可能尚未真正执行完，此时删除存在提前删除的风险，
     * 异步消费场景需 consumer 自行保证幂等 / 不依赖自动删除。
     */
    private List<DelayTask> processBatch(List<DelayTask> batch) {
        List<DelayTask> success = batch;
        Set<String> retriedTaskIds = new HashSet<>();
        if (consumer == null) {
            return List.of();
        }
        try {
            consumer.accept(batch, this);
        } catch (Exception ex) {
            // 队列配置了重试策略才尝试重新调度
            if (retryPolicy != null && retryPolicy != RetryPolicy.NO_RETRY) {
                batch.forEach(task -> {
                    Optional<Long> nextRetryMillis = retryPolicy.getNextRetryMillis(task.getRetryCount() + 1);
                    if (nextRetryMillis.isEmpty()) {
                        return; // 超过最大重试次数，丢弃
                    }
                    // 把执行错误的 task 重新设置 delay 时间重新调度
                    DelayTask retryTask = task.clone();
                    retryTask.setRetryCount(task.getRetryCount() + 1);
                    retryTask.setDelayMillis(nextRetryMillis.get());
                    retryTask.setEnqueueTimestamp(System.currentTimeMillis());
                    enqueue(retryTask);
                    retriedTaskIds.add(task.getTaskId());
                });
            }
            success = List.of();
        }
        // 处理完成（成功或被丢弃）后清理任务体；重试的任务体已在 enqueue 中覆盖，保留不删
        List<String> toDelete = batch.stream()
                .map(DelayTask::getTaskId)
                .filter(id -> !retriedTaskIds.contains(id))
                .toList();
        if (!toDelete.isEmpty()) {
            redissonClient.getKeys().delete(toDelete.toArray(String[]::new));
        }
        return success;
    }
}
