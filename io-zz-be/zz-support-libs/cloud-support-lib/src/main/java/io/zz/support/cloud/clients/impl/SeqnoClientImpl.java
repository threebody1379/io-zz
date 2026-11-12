package io.zz.support.cloud.clients.impl;

import io.zz.support.cloud.config.CloudProperties;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.exception.ResultCode;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 发号器本地缓存客户端，实现风格对齐 {@link ConfigClientImpl}：
 * 构造器注入 {@code endpoint / executor / supplier}，传输层由 {@code CloudConfig} 装配，实现类不含 Spring 注解。
 * <p>
 * 取号链路：{@link #next(String, Map)} 只从本地队列读取 → 剩余量低于低水位时异步再补一批
 * （{@code batchSize}，默认 20）→ 只有缓存为空（首次取号或恰好耗尽）才同步等待一次批量发号。
 * 同一 {@code sceneCode + params} 的补充用一把锁单飞，避免并发补充重复消耗服务端流水或打乱编码顺序。
 */
@Slf4j
public class SeqnoClientImpl implements SeqnoClient {

    /**
     * 默认每批取号个数，可由 {@code endpoints.seqno.config.batchSize} 覆盖。
     */
    public static final int DEFAULT_BATCH_SIZE = 20;

    /**
     * 服务端 {@code SeqnoSceneServiceImpl#MAX_BATCH} 的上限，避免配置过大直接被服务端拒绝。
     */
    public static final int MAX_BATCH_SIZE = 1000;

    private final BatchSupplier supplier;
    private final int batchSize;
    private final int lowWatermark;
    private final ScheduledThreadPoolExecutor executor;
    private final ConcurrentMap<BatchKey, BatchBuffer> buffers = new ConcurrentHashMap<>();

    @Builder
    public SeqnoClientImpl(CloudProperties.Endpoint endpoint,
                           ScheduledThreadPoolExecutor executor,
                           BatchSupplier supplier) {
        if (supplier == null) {
            throw ResultCode.INVALID_PARAMS.toException("seqno BatchSupplier 不能为空");
        }
        CloudProperties.Endpoint point = Optional.ofNullable(endpoint).orElse(CloudProperties.Endpoint.EMPTY);
        this.supplier = supplier;
        this.batchSize = Math.min(configInt(point, "batchSize", DEFAULT_BATCH_SIZE), MAX_BATCH_SIZE);
        // 默认剩一半时后台补充；lowWatermark 不能大于每批数量，否则会一直触发补充
        int watermark = configInt(point, "lowWatermark", Math.max(1, batchSize / 2));
        this.lowWatermark = Math.min(watermark, batchSize);
        this.executor = executor;
    }

    @Override
    public String next(String sceneCode, Map<String, Object> params) {
        if (sceneCode == null || sceneCode.isBlank()) {
            throw ResultCode.INVALID_PARAMS.toException("seqno 场景编码不能为空");
        }
        BatchKey key = new BatchKey(sceneCode, params);
        BatchBuffer buffer = buffers.computeIfAbsent(key, ignored -> new BatchBuffer());

        // 常规路径：纯本地读取，不发起远程调用
        String code = buffer.poll();
        if (code == null) {
            try {
                refill(key, buffer, true);
            } catch (Exception e) {
                throw ResultCode.NETWORK_FAILURE.toException("批量发号失败, sceneCode: {}", sceneCode, e);
            }
            code = buffer.poll();
        }
        if (code == null) {
            throw ResultCode.NETWORK_FAILURE.toException("发号服务未返回编码, sceneCode: {}", sceneCode);
        }
        if (buffer.size() <= lowWatermark) {
            scheduleRefill(key, buffer);
        }
        return code;
    }

    /**
     * 补充一批编码。blocking=true 用于缓存耗尽的同步兜底（等待在途补充完成）；
     * blocking=false 用于后台预取（已有补充在途就直接跳过）。
     */
    private void refill(BatchKey key, BatchBuffer buffer, boolean blocking) {
        if (blocking) {
            buffer.lock.lock();
        } else if (!buffer.lock.tryLock()) {
            return;
        }
        try {
            // 其它线程刚补过就不再取号，避免重复消耗服务端流水
            if (buffer.size() > lowWatermark) {
                return;
            }
            GenerateResp resp = supplier.generate(key.sceneCode(), batchSize, key.params());
            List<String> codes = resp == null ? null : resp.getCodes();
            if (codes == null || codes.isEmpty()) {
                log.warn("seqno 批量发号返回空编码, sceneCode: {}", key.sceneCode());
                return;
            }
            codes.stream().filter(Objects::nonNull).forEach(buffer::offer);
        } finally {
            buffer.lock.unlock();
        }
    }

    private void scheduleRefill(BatchKey key, BatchBuffer buffer) {
        // 未注入线程池时退化为「只在耗尽时同步补充」；prefetching 保证同一批次只排一个后台任务
        if (executor == null || !buffer.prefetching.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    refill(key, buffer, false);
                } catch (Exception e) {
                    log.warn("seqno 后台补充失败, sceneCode: {}", key.sceneCode(), e);
                } finally {
                    buffer.prefetching.set(false);
                }
            });
        } catch (RejectedExecutionException e) {
            buffer.prefetching.set(false);
            log.warn("seqno 后台补充被拒绝, sceneCode: {}", key.sceneCode(), e);
        }
    }

    private static int configInt(CloudProperties.Endpoint endpoint, String key, int defaultValue) {
        Object value = endpoint.getConfig().get(key);
        if (value == null) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.toString());
            if (parsed > 0) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            // 落到下面的告警，用默认值兜底
        }
        log.warn("seqno 端点配置 {} 非法: {}，使用默认值 {}", key, value, defaultValue);
        return defaultValue;
    }

    /**
     * 场景 + 模板变量共同决定一段编码，因此两者一起作为缓存 key。
     */
    private record BatchKey(String sceneCode, Map<String, Object> params) {
        BatchKey {
            // params 可能是调用方的可变 Map 或含 null 值（Map.copyOf 不允许 null），固定为不可变副本
            params = params == null ? Map.of() : Collections.unmodifiableMap(new HashMap<>(params));
        }
    }

    private static final class BatchBuffer {
        private final Queue<String> codes = new ConcurrentLinkedQueue<>();
        private final AtomicInteger size = new AtomicInteger();
        private final AtomicBoolean prefetching = new AtomicBoolean();
        private final ReentrantLock lock = new ReentrantLock();

        String poll() {
            String code = codes.poll();
            if (code != null) {
                size.decrementAndGet();
            }
            return code;
        }

        void offer(String code) {
            codes.offer(code);
            size.incrementAndGet();
        }

        int size() {
            return size.get();
        }
    }
}
