package io.zz.support.redis.queue;

import com.google.common.base.Preconditions;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.UUIDBuilder;
import lombok.*;
import org.springframework.beans.BeanUtils;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

@Data
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class DelayTask {
    private static final long MAX_DELAY_MILLIS = TimeUnit.DAYS.toMillis(10);
    String taskId;
    Long enqueueTimestamp;
    Long delayMillis;
    /**
     * 当前已经重试的次数. 根据队列上的retry策略来决定是否继续重试
     */
    int retryCount;
    Map<String, Object> data;

    @Builder
    public DelayTask(Long delayMillis, Object data, int retryCount) {
        Preconditions.checkArgument(delayMillis > 0 && delayMillis < MAX_DELAY_MILLIS);
        Objects.requireNonNull(data);
        Preconditions.checkArgument(!(data instanceof Collection), "collection not supported");

        this.data = JsonUtil.toMap(JsonUtil.toJsonString(data));
        this.delayMillis = delayMillis;
        this.enqueueTimestamp = System.currentTimeMillis();
        this.taskId = UUIDBuilder.generateLongUuid();
        this.retryCount = retryCount;
    }

    public DelayTask clone() {
        DelayTask task = new DelayTask();
        BeanUtils.copyProperties(this, task);
        return task;
    }

    public String toJSONString() {
        return JsonUtil.toJsonString(this);
    }
}
