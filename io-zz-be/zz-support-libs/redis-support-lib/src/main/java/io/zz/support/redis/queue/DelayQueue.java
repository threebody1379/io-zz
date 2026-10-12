package io.zz.support.redis.queue;

import com.google.common.hash.Hashing;

import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

public interface DelayQueue {

    /**
     * 将任务访问延迟队列，并返回存根。
     * 根据存根可以来删除 task
     *
     */
    String enqueue(DelayTask delayTask);

    default boolean enqueue(Long delayMillis, Object data) {
        return enqueue(DelayTask.builder()
                .delayMillis(delayMillis)
                .data(data)
                .build()).isBlank();
    }

    boolean remove(String ticket);

    String getQueueName();

    /**
     * 用于把队列固定分配到某个轮询线程（见 {@link DelayQueueBuilderImpl}）。
     */
    default int hash() {
        return Math.abs(Hashing.murmur3_32_fixed().hashString(getQueueName(), Charset.defaultCharset()).asInt());
    }
}
