package io.zz.flow.instance.runtime;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.lock.DistributedLock;
import io.zz.support.redis.lock.LockOptions;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Set;

/**
 * 运行时同步执行器：把「引擎侧自行推进」的实例补齐待办 / 抄送 / 终态。
 * <p>
 * 由三个入口复用（都保证幂等，可重复调用）：
 * 1. {@link InstanceRuntimeSyncJob}：低频全量补偿（兜底，覆盖事件丢失 / 服务重启）；
 * 2. 引擎事件链路：{@link FlowableInstanceEventListener} 登记并按 1s 窗口合并发布
 *    → {@link FlowableInstanceEventConsumer} 消费，按 {@link SyncHint} 只跑必要分支；
 * 3. iam 组织变更事件：只做待办对齐，不走本类全量编排。
 * <p>
 * 并发控制：事件消费线程、兜底任务、业务请求可能同时重放同一实例，而 {@code flow_instance_task}
 * 没有可表达加签语义的唯一键（同一引擎任务 + 同一人可能因撤回加签后再次加签产生多条记录），
 * 因此这里按引擎实例ID加分布式锁串行化，并把整轮同步放进一个事务：要么全成功，要么整体回滚，
 * 不留半同步状态。抢不到锁直接跳过，本轮变更由下一次事件 / 兜底轮次覆盖。
 * <p>
 * 调用方必须已经设置好租户上下文（{@code DataIsolationContext.init(tenantId)}）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RuntimeSyncExecutor {

    private static final String LOCK_SCENE = "flow:runtime-sync";

    private final InstanceService instanceService;
    private final InstanceTaskService instanceTaskService;
    private final ProcessRuntimeGateway runtimeGateway;
    private final DistributedLock distributedLock;
    private final FlowRuntimeMetrics metrics;

    /** 全量兜底入口（定时任务 / 人工补偿） */
    @Transactional(rollbackFor = Throwable.class)
    public boolean sync(Instance instance) {
        return syncLocked(instance, SyncHint.full());
    }

    /** 事件链路入口：按合并的引擎事件类型裁剪同步范围 */
    @Transactional(rollbackFor = Throwable.class)
    public boolean sync(Instance instance, SyncHint hint) {
        return syncLocked(instance, hint == null ? SyncHint.full() : hint);
    }

    private boolean syncLocked(Instance instance, SyncHint hint) {
        Long instanceId = instance.getId();
        String processInstanceId = instance.getFlowableProcessInstanceId();
        if (processInstanceId == null || processInstanceId.isBlank()) {
            log.warn("[flow] 实例 {} 缺少引擎流程实例ID，跳过运行时同步", instanceId);
            return false;
        }
        boolean[] finished = new boolean[1];
        boolean locked = distributedLock.tryExecute(LOCK_SCENE, processInstanceId, LockOptions.noWait(),
                () -> finished[0] = doSync(instance, hint));
        if (!locked) {
            metrics.recordSyncSkipped();
            log.debug("[flow] 引擎实例 {} 正由其它节点同步，跳过本轮", processInstanceId);
        }
        return locked && finished[0];
    }

    private boolean doSync(Instance instance, SyncHint hint) {
        Long instanceId = instance.getId();
        String processInstanceId = instance.getFlowableProcessInstanceId();
        boolean alive = runtimeGateway.isAlive(processInstanceId);
        if (alive) {
            // 组织变动对齐只由全量兜底 / iam 组织变更事件驱动，事件链路不需要每轮重算
            if (hint.isReconcile()) {
                instanceService.reconcileTasks(instance, WebOperator.SYS);
            }
            // 超时已拆到 InstanceTimeoutJob 按到期待办定点驱动，事件链路不扫超时
            if (hint.isTimeout()) {
                instanceTaskService.process(InstanceTaskService.ProcessReq.builder()
                        .action(InstanceTaskProcessor.Action.TIMEOUT)
                        .instanceId(instanceId)
                        .operator(WebOperator.SYS)
                        .build());
            }
            if (hint.isTasks()) {
                instanceService.syncTasks(instance, WebOperator.SYS);
            }
        }
        if (hint.isCcs()) {
            // 抄送按「已流经节点」幂等生成，引擎已结束也要补（终止前流经的抄送节点仍需可见）
            instanceService.syncCcs(instance, WebOperator.SYS);
        }
        // 超时驳回 / 无人节点自动驳回都会在本轮终止实例，需重新判断
        if (alive && runtimeGateway.isAlive(processInstanceId)) {
            return false;
        }
        Instance.Status status = runtimeGateway.isAutoRefused(processInstanceId)
                ? Instance.Status.REJECTED
                : Instance.Status.APPROVED;
        instanceService.finish(instanceId, status, WebOperator.SYS);
        log.info("[flow] 实例 {}（引擎实例 {}）已结束，回填终态 {}", instanceId, processInstanceId, status);
        return true;
    }

    /**
     * 本轮同步范围：由事件类型提示推导，仅用于减少无谓查询，不承载一致性语义。
     * <p>
     * 事件提示缺失 / 出现未知类型时退化为全量；乱序与重复投递由引擎权威状态重放 + 全量兜底保证。
     */
    @Getter
    public static class SyncHint {

        private static final Set<String> KNOWN = Set.of(
                "TASK_CREATED", "TASK_COMPLETED", "ACTIVITY_COMPLETED",
                "PROCESS_COMPLETED", "PROCESS_CANCELLED", "TIMER_FIRED");

        private final boolean reconcile;
        private final boolean timeout;
        private final boolean tasks;
        private final boolean ccs;

        private SyncHint(boolean reconcile, boolean timeout, boolean tasks, boolean ccs) {
            this.reconcile = reconcile;
            this.timeout = timeout;
            this.tasks = tasks;
            this.ccs = ccs;
        }

        /** 全量：低频兜底任务使用 */
        public static SyncHint full() {
            return new SyncHint(true, true, true, true);
        }

        /** 事件链路：只跑与本次引擎事件相关的分支 */
        public static SyncHint fromEventTypes(List<String> eventTypes) {
            // Set.of 对 contains(null) 会抛 NPE：外部消息体里的脏值先挡掉，退化为全量
            if (CollectionUtils.isEmpty(eventTypes)
                    || eventTypes.stream().anyMatch(t -> t == null || !KNOWN.contains(t))) {
                return full();
            }
            Set<String> types = Set.copyOf(eventTypes);
            boolean ended = types.contains("PROCESS_COMPLETED") || types.contains("PROCESS_CANCELLED");
            boolean tasks = (types.contains("TASK_CREATED") || types.contains("TASK_COMPLETED")
                    || types.contains("ACTIVITY_COMPLETED") || types.contains("TIMER_FIRED")) && !ended;
            // 抄送节点是 serviceTask，完成时派发 ACTIVITY_COMPLETED；流程结束 / 驳回后也要补抄送
            boolean ccs = ended || types.contains("ACTIVITY_COMPLETED")
                    || types.contains("TASK_COMPLETED") || types.contains("TIMER_FIRED");
            return new SyncHint(false, false, tasks, ccs);
        }
    }
}
