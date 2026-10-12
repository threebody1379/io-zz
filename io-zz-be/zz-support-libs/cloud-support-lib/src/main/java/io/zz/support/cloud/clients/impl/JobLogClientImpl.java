package io.zz.support.cloud.clients.impl;

import io.zz.support.cloud.config.CloudProperties;
import io.zz.support.cloud.server.ServerCenter;
import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.cloud.vo.JobLogVO;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 任务日志批量上报的默认实现（内存暂存 + 批量上报）：
 * <ul>
 *     <li>{@link #report(JobLogVO)} 只把日志放入暂存队列并返回，不阻塞业务线程；</li>
 *     <li>队列达到 {@code batchSize}（默认 50）条时立即触发一次异步批量上报，避免延迟堆积；</li>
 *     <li>启动后每隔 {@code flushIntervalSeconds}（默认 60s）由定时任务兜底 flush 一次，低流量下日志也不会长期滞留。</li>
 * </ul>
 * 上报使用 {@link org.springframework.web.client.RestClient} POST 到目标服务
 * （{@link ServerCenter} 按服务名解析实例地址 + endpoint.path 拼接），
 * 请求体结构与 infra 侧 {@code /job-log/save-batch} 契约一致。
 * 日志上报失败只记录告警并丢弃该批（日志不允许拖垮或阻塞业务主流程），也不会中断后续的周期调度。
 */
@Slf4j
public class JobLogClientImpl implements JobLogClient {
    private final AtomicBoolean initialized = new AtomicBoolean(false);

    /**
     * 日志暂存缓冲（仅内存，无界；量大时 flush 循环 drain，理论上限由业务吞吐与上报周期共同决定）
     */
    private final BlockingQueue<JobLogVO> buffer = new LinkedBlockingQueue<>();

    /**
     * flush 互斥标记：同一时刻只允许一个线程 drain 上报，避免阈值触发与定时兜底并发重复发
     */
    private final AtomicBoolean flushing = new AtomicBoolean();

    /**
     * 单批上报条数：缓冲达到该条数即触发一次上报
     */
    private final Integer batchSize;

    private final ScheduledThreadPoolExecutor executor;
    private final JobLogFunction jobLogFunction;

    @Builder
    public JobLogClientImpl(CloudProperties.Endpoint endpoint,
                            ScheduledThreadPoolExecutor executor,
                            JobLogFunction jobLogFunction) {
        CloudProperties.Endpoint point = Optional.ofNullable(endpoint).orElse(CloudProperties.Endpoint.EMPTY);

        Long intervalSecs = Optional.ofNullable(point.getConfig().get("intervalSecs"))
                .map(e -> Long.parseLong(e.toString()))
                .orElse(60L);
        Long initialDelaySecs = Optional.ofNullable(point.getConfig().get("initialDelaySecs"))
                .map(e -> Long.parseLong(e.toString()))
                .orElse(60L);
        this.batchSize = Optional.ofNullable(point.getConfig().get("batchSize"))
                .map(e -> Integer.parseInt(e.toString()))
                .orElse(50);

        this.executor = executor;
        this.jobLogFunction = Optional.ofNullable(jobLogFunction).orElse(new JobLogFunction() {
            @Override
            public void consume(List<JobLogVO> logs) {
            }

            @Override
            public GetPreviousContextResp getPreviousContext(String handler) {
                return GetPreviousContextResp.EMPTY;
            }
        });
        if (executor == null) {
            return;
        }
        executor.scheduleWithFixedDelay(this::flushSafely, initialDelaySecs, intervalSecs, TimeUnit.SECONDS);
        initialized.set(true);
    }

    @Override
    public void report(JobLogVO jobLogVO) {
        if (jobLogVO == null || !initialized.get()) {
            return;
        }
        buffer.add(jobLogVO);
        // 达到阈值时异步触发上报：不让业务线程等待 HTTP
        if (buffer.size() >= batchSize) {
            try {
                executor.execute(this::flushSafely);
            } catch (RejectedExecutionException e) {
                log.warn("JobLogClient executor 已关闭，待上报 {} 条", buffer.size());
            }
        }
    }

    /**
     * 查询上一次执行上下文。远程调用可能返回 null（接口异常被降级、无历史记录），统一兜底为空响应，
     * 调用方无需判空；查询失败由实现内部负责，不在这里吞异常。
     */
    @Override
    public GetPreviousContextResp getPreviousContext(String handler) {
        return Optional.ofNullable(jobLogFunction.getPreviousContext(handler))
                .orElse(GetPreviousContextResp.EMPTY);
    }


    /**
     * 周期任务入口：任何异常都不能中断后续的周期调度，否则 ScheduledThreadPoolExecutor 会取消后续执行。
     */
    private void flushSafely() {
        try {
            flush();
        } catch (Throwable ex) {
            log.error("上报JobLog失败", ex);
        }
    }

    private void flush() {
        if (buffer.isEmpty()) {
            return;
        }
        if (!flushing.compareAndSet(false, true)) {
            return;
        }
        try {
            List<JobLogVO> batch = new ArrayList<>(batchSize);
            while (buffer.drainTo(batch, batchSize) > 0) {
                jobLogFunction.consume(batch);

                batch.clear();
            }
        } catch (Exception ex) {
            //忽略
        } finally {
            // 必须复位，否则一次异常会让后续所有 flush 都被 CAS 挡住，永久停止上报
            flushing.set(false);
        }
    }
}
