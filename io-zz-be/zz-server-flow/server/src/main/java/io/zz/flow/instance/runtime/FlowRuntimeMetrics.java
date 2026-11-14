package io.zz.flow.instance.runtime;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * 流程运行时链路指标（进程内累计值）。
 * <p>
 * 工程未引入 Micrometer / actuator，这里用无依赖的累加器 + 周期日志暴露关键指标，
 * 用于判断「事件链路是否真的在承担实时同步」，以及兜底任务能否安全降频：
 * 关注 {@code published / consumed / consumeFailed}（事件链路）、
 * {@code jobScanned / jobFinished}（兜底命中率）、{@code pending / publishDropped}（积压与丢弃）。
 * <p>
 * 多节点部署时各节点分别累计，排障需结合实例维度日志；计数器只增不减（重启归零）。
 */
@Slf4j
@Component
public class FlowRuntimeMetrics {

    private final LongAdder registered = new LongAdder();
    private final LongAdder published = new LongAdder();
    private final LongAdder publishFailed = new LongAdder();
    private final LongAdder publishDropped = new LongAdder();
    private final LongAdder consumed = new LongAdder();
    private final LongAdder consumeFailed = new LongAdder();
    private final LongAdder consumeLatencyTotal = new LongAdder();
    private final LongAdder syncSkipped = new LongAdder();
    private final LongAdder jobScanned = new LongAdder();
    private final LongAdder jobFinished = new LongAdder();
    private final LongAdder jobFailed = new LongAdder();
    private final LongAdder timeoutHandled = new LongAdder();
    private final LongAdder orgReconciled = new LongAdder();

    private final AtomicLong consumeLatencyMax = new AtomicLong();
    private final AtomicLong pending = new AtomicLong();
    private final AtomicLong lastReportedTotal = new AtomicLong();

    public void recordRegistered() {
        registered.increment();
    }

    public void recordPublished() {
        published.increment();
    }

    public void recordPublishFailed() {
        publishFailed.increment();
    }

    public void recordPublishDropped() {
        publishDropped.increment();
    }

    public void recordConsumed(long latencyMillis) {
        consumed.increment();
        consumeLatencyTotal.add(latencyMillis);
        consumeLatencyMax.accumulateAndGet(latencyMillis, Math::max);
    }

    public void recordConsumeFailed() {
        consumeFailed.increment();
    }

    /** 同一引擎实例已有节点在同步，跳过本轮重放 */
    public void recordSyncSkipped() {
        syncSkipped.increment();
    }

    public void recordJob(int scanned, int finished, int failed) {
        jobScanned.add(scanned);
        jobFinished.add(finished);
        jobFailed.add(failed);
    }

    public void recordTimeout(int instanceCount) {
        timeoutHandled.add(instanceCount);
    }

    public void recordOrgReconciled(int instanceCount) {
        orgReconciled.add(instanceCount);
    }

    public void recordPending(int size) {
        pending.set(size);
    }

    /** 供监控 / 单测取快照，key 稳定可直接落到日志采集 */
    public Map<String, Object> snapshot() {
        long totalConsumed = consumed.sum();
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("pending", pending.get());
        snapshot.put("registered", registered.sum());
        snapshot.put("published", published.sum());
        snapshot.put("publishFailed", publishFailed.sum());
        snapshot.put("publishDropped", publishDropped.sum());
        snapshot.put("consumed", totalConsumed);
        snapshot.put("consumeFailed", consumeFailed.sum());
        snapshot.put("consumeAvgMillis", totalConsumed == 0 ? 0 : consumeLatencyTotal.sum() / totalConsumed);
        snapshot.put("consumeMaxMillis", consumeLatencyMax.get());
        snapshot.put("syncSkipped", syncSkipped.sum());
        snapshot.put("jobScanned", jobScanned.sum());
        snapshot.put("jobFinished", jobFinished.sum());
        snapshot.put("jobFailed", jobFailed.sum());
        snapshot.put("timeoutHandled", timeoutHandled.sum());
        snapshot.put("orgReconciled", orgReconciled.sum());
        return snapshot;
    }

    /** 每分钟打一条汇总日志；无新事件时不刷屏 */
    @Scheduled(fixedDelay = 60_000, scheduler = "flowRuntimeScheduler")
    public void report() {
        Map<String, Object> snapshot = snapshot();
        long total = registered.sum() + consumed.sum() + jobScanned.sum();
        if (total == lastReportedTotal.get()) {
            return;
        }
        lastReportedTotal.set(total);
        log.info("[flow] 运行时链路指标 {}", snapshot);
    }
}
