package io.zz.support.redis.queue;

import java.util.List;
import java.util.function.BiConsumer;

public interface DelayQueueBuilder {

    /**
     * 构建一个延迟队列. 构建完成后使用DelayQueue.enqueue加入延迟任务. 任务到期后回调consumer处理
     *
     * @param queueName
     * @param retryPolicy 重试补偿策略,处理当消息失败后如何通过retry来补偿数据.
     *                    注意如果maxFetchSize>1,在批量消费的过程中其中有一条数据异常失败, 会导致批量数据全部被重试
     *                    使用retryPolicy需要小心. maxFetchSize建议设置为1.
     *                    如果不需要retry请填写NO_RETRY
     * @param consumer
     * @return
     */
    DelayQueue build(String queueName, RetryPolicy retryPolicy, BiConsumer<List<DelayTask>, DelayQueue> consumer);

    /**
     * 构建一个延迟队列, 默认每次处理一个DelayTask
     *
     * @param queueName
     * @param consumer
     * @return
     */
    default DelayQueue build(String queueName, BiConsumer<List<DelayTask>, DelayQueue> consumer) {
        return build(queueName, RetryPolicy.NO_RETRY, consumer);
    }


}
