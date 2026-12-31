package io.zz.flow.instance.runtime;

import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.FlowInstanceChangedPayload;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.event.producer.EventProducer;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flowable 引擎事件监听与发布端（只登记 + 定时发布，不做业务处理）。
 * <p>
 * 需要它的原因：「定时器到点、自动通过节点、边界事件、终止事件」等推进发生在引擎异步线程里，
 * 不经过任何业务接口，单靠低频全量补偿会有秒级到分钟级的可见性延迟。
 * <p>
 * 设计约束：
 * 1. {@link #onEvent} 运行在引擎命令线程内（事务尚未提交），只登记 processInstanceId / 事件类型 /
 *    线程上可见的租户到内存 Map，不做查询写库、不阻塞引擎；真正的消息发送由独立调度线程
 *    {@link #flush()} 负责，避免把发送 IO 放进引擎调用栈；
 * 2. 为什么不在 {@code onEvent} 里直接发：一次推进会触发多个引擎事件，直接发会产生多条消息；
 *    且命令线程事务未提交，发送 IO 不应进入引擎调用栈。故用 1s 窗口按引擎实例合并，
 *    发布内容带上合并的事件类型与租户提示，消费端据此只跑必要的同步分支；
 * 3. 本类自持 {@link EventProducer}，登记与发布收口在同一组件，无需独立的发布端类。
 * <p>
 * 发布失败回灌带指数退避与次数上限，待发布集合有容量上限：broker 长时间不可用时不会每 1s
 * 全量重投刷屏，超限丢弃由 {@link InstanceRuntimeSyncJob} 的全量兜底覆盖。
 * 合并窗口内的信号是进程内状态，进程重启后同样依赖兜底任务恢复。
 */
@Slf4j
@Component
public class FlowableInstanceEventListener implements FlowableEventListener {

    /** 关心的事件：任务增减、节点完成（抄送 / 自动通过）、流程结束或取消、定时器到点 */
    private static final Set<FlowableEngineEventType> WATCHED = Set.of(
            FlowableEngineEventType.TASK_CREATED,
            FlowableEngineEventType.TASK_COMPLETED,
            FlowableEngineEventType.ACTIVITY_COMPLETED,
            FlowableEngineEventType.PROCESS_COMPLETED,
            FlowableEngineEventType.PROCESS_CANCELLED,
            FlowableEngineEventType.TIMER_FIRED);

    /** 待登记上限（超出丢弃并告警，由兜底任务覆盖） */
    private static final int MAX_PENDING = 10_000;

    /** 单条信号最大发布尝试次数 */
    private static final int MAX_ATTEMPTS = 8;

    /** 退避上限 */
    private static final long MAX_BACKOFF_MILLIS = 60_000L;

    /** 发布延迟超过该阈值时告警（正常为 1s 合并窗口 + 发送耗时） */
    private static final long SLOW_PUBLISH_MILLIS = 5_000L;

    /** 待发布的引擎流程实例信号，key = processInstanceId */
    private final Map<String, PendingSignal> pending = new ConcurrentHashMap<>();

    private final FlowRuntimeMetrics metrics;
    private final EventProducer eventProducer;

    public FlowableInstanceEventListener(FlowRuntimeMetrics metrics, EventProducer eventProducer) {
        this.metrics = metrics;
        this.eventProducer = eventProducer;
    }

    @Override
    public void onEvent(FlowableEvent event) {
        if (!(event.getType() instanceof FlowableEngineEventType type) || !WATCHED.contains(type)) {
            return;
        }
        if (!(event instanceof FlowableEngineEvent engineEvent)) {
            return;
        }
        register(engineEvent.getProcessInstanceId(), type.name(), currentTenantId());
    }

    /** 兼容「仅知道引擎实例ID」的登记（发布失败回灌 / 人工补偿） */
    public void register(String processInstanceId) {
        register(processInstanceId, null, null);
    }

    private void register(String processInstanceId, String eventType, Long tenantId) {
        if (StringUtils.isBlank(processInstanceId)) {
            return;
        }
        if (pending.size() >= MAX_PENDING && !pending.containsKey(processInstanceId)) {
            metrics.recordPublishDropped();
            log.warn("[flow] 待发布引擎事件已达上限 {}，丢弃实例 {} 的登记，由全量补偿兜底",
                    MAX_PENDING, processInstanceId);
            return;
        }
        pending.compute(processInstanceId, (key, existing) -> {
            PendingSignal signal = existing == null ? new PendingSignal(processInstanceId) : existing;
            signal.addType(eventType);
            if (signal.getTenantId() == null) {
                signal.setTenantId(tenantId);
            }
            return signal;
        });
        metrics.recordRegistered();
        metrics.recordPending(pending.size());
    }

    /** 引擎业务线程有租户上下文时带上，异步执行器线程取不到则由消费端跨租户反查 */
    private Long currentTenantId() {
        return DataIsolationContext.getTenantOpt()
                .map(isolation -> isolation.getTenantId())
                .orElse(null);
    }

    /**
     * 定时发布：独立调度线程 drain → send，避免把发送 IO 放进引擎命令线程。
     * <p>
     * 1s 窗口按引擎实例合并，发布内容带上合并的事件类型与租户提示，消费端据此只跑必要的同步分支。
     * 发送失败的异常由本方法捕获后 {@link #requeue} 退避重投；注意异步发送的失败只走 SendCallback、
     * catch 不到，仍以全量补偿为最后防线。
     */
    @Scheduled(fixedDelay = 1000, scheduler = "flowRuntimeScheduler")
    public void flush() {
        for (PendingSignal signal : drain()) {
            long delay = System.currentTimeMillis() - signal.getOccurredAt();
            try {
                eventProducer.send(FlowEventCode.FLOW_INSTANCE_CHANGED,
                        FlowInstanceChangedPayload.builder()
                                .processInstanceId(signal.getProcessInstanceId())
                                .tenantId(signal.getTenantId())
                                .eventTypes(signal.typeList())
                                .occurredAt(signal.getOccurredAt())
                                .build());
                metrics.recordPublished();
                if (delay > SLOW_PUBLISH_MILLIS) {
                    log.warn("[flow] 引擎实例 {} 事件发布延迟 {} ms", signal.getProcessInstanceId(), delay);
                }
            } catch (Exception e) {
                requeue(signal);
                metrics.recordPublishFailed();
                log.warn("[flow] 引擎实例 {} 事件发布失败，已退避重投（第 {} 次）",
                        signal.getProcessInstanceId(), signal.getAttempts(), e);
            }
        }
    }

    @Override
    public boolean isFailOnException() {
        // 登记失败不能影响引擎事务
        return false;
    }

    @Override
    public boolean isFireOnTransactionLifecycleEvent() {
        return false;
    }

    @Override
    public String getOnTransaction() {
        return null;
    }

    /**
     * 取出并清空「已到重投时间」的信号；发布期间新登记的同实例事件留在下一轮。
     */
    public List<PendingSignal> drain() {
        if (pending.isEmpty()) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        List<PendingSignal> due = new ArrayList<>();
        for (Map.Entry<String, PendingSignal> entry : pending.entrySet()) {
            PendingSignal signal = entry.getValue();
            if (signal.getNextAttemptAt() > now) {
                continue;
            }
            if (pending.remove(entry.getKey(), signal)) {
                due.add(signal);
            }
        }
        metrics.recordPending(pending.size());
        return due;
    }

    /**
     * 发布失败回灌：指数退避后重投，超过次数上限丢弃（由兜底任务覆盖）。
     * 若回灌期间该实例又有新登记，合并事件类型而不是覆盖，避免丢失同步提示。
     */
    public void requeue(PendingSignal signal) {
        if (signal == null || StringUtils.isBlank(signal.getProcessInstanceId())) {
            return;
        }
        signal.setAttempts(signal.getAttempts() + 1);
        if (signal.getAttempts() > MAX_ATTEMPTS) {
            metrics.recordPublishDropped();
            log.warn("[flow] 引擎实例 {} 事件重投 {} 次仍失败，已丢弃，由全量补偿兜底",
                    signal.getProcessInstanceId(), signal.getAttempts());
            return;
        }
        long backoff = Math.min(MAX_BACKOFF_MILLIS, 1000L << signal.getAttempts());
        signal.setNextAttemptAt(System.currentTimeMillis() + backoff);
        pending.merge(signal.getProcessInstanceId(), signal, (existing, failed) -> {
            existing.mergeTypes(failed.getEventTypes());
            return existing;
        });
        metrics.recordPending(pending.size());
    }

    /** 待发布的引擎流程实例数（监控 / 单测用） */
    int pendingSize() {
        return pending.size();
    }

    /** 一个引擎实例在合并窗口内的登记信号 */
    @Getter
    public static class PendingSignal {

        private final String processInstanceId;

        @Setter
        private Long tenantId;

        private final Set<String> eventTypes = ConcurrentHashMap.newKeySet();

        /** 首次登记时间（epoch millis） */
        private final long occurredAt = System.currentTimeMillis();

        @Setter
        private int attempts;

        @Setter
        private long nextAttemptAt;

        PendingSignal(String processInstanceId) {
            this.processInstanceId = processInstanceId;
        }

        public void addType(String eventType) {
            if (StringUtils.isNotBlank(eventType)) {
                eventTypes.add(eventType);
            }
        }

        public void mergeTypes(Set<String> types) {
            if (types != null) {
                eventTypes.addAll(types);
            }
        }

        public List<String> typeList() {
            return List.copyOf(eventTypes);
        }
    }
}
