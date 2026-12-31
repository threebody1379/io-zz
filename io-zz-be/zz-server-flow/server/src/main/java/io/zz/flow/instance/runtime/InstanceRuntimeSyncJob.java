package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 流程运行时补偿任务（兜底）：延迟器（定时器）到点、异步节点推进后的待办与终态补齐。
 * <p>
 * 延迟器编译为 BPMN 定时器中间捕获事件，到点由 Flowable 异步执行器推进流程；该推进不经过业务接口，
 * 因此不会触发待办/抄送同步，流程走完也不会回填实例终态。实时链路为
 * {@link FlowableInstanceEventListener} 登记并按 1s 窗口合并发布事件 →
 * {@link FlowableInstanceEventConsumer} 消费（事件后 ~1s 定点同步），本任务退化为低频对账兜底
 * （事件丢失、服务重启、消费失败、跨天的长延迟、组织变动后的候选人重对齐）。
 * 审批超时由 {@link InstanceTimeoutJob} 每 30s 定点驱动，不依赖本任务的全量扫描。
 * <p>
 * 多租户：定时任务没有登录上下文，直接查询会被租户隔离过滤成 {@code tenant_id = -1}，
 * 因此先跨租户取出「存在审批中实例」的租户，再逐个租户切换上下文（{@link DataIsolationContext#init(Long)}）
 * 后按 id 游标轮转扫描，保证读写都落在正确租户。
 * <p>
 * 调度走 {@code @JobWatcher}（依赖启动类的 {@code @EnableScheduling}）：分布式锁保证多实例同时只有一个在跑，
 * 执行结果（扫描/收尾/失败数）上报为任务日志；游标为进程内状态，抢到锁的节点变化时从头扫描，同步逻辑本身幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceRuntimeSyncJob {

    /** 单次扫描的实例数（按 id 游标轮转，避免一次捞全表） */
    private static final int BATCH_SIZE = 200;

    private final InstanceService instanceService;
    private final InstanceMapper instanceMapper;
    private final RuntimeSyncExecutor syncExecutor;
    private final FlowRuntimeMetrics metrics;

    /** 每个租户的扫描游标：上次处理到的实例 id（0 表示从头开始） */
    private final Map<Long, Long> cursors = new ConcurrentHashMap<>();

    /**
     * 每 5 分钟对账一次（首次延迟 60 秒避开启动期）；锁等待 1 秒拿不到即跳过本轮。
     * <p>
     * 实时性由事件链路（~1s）与 {@link InstanceTimeoutJob}（30s）承担，这里只负责最终一致性，
     * 降频后可把「全量扫一遍所有审批中实例」的库/引擎开销降一个数量级。
     */
    @JobWatcher(name = "flow-runtime-sync", fixedDelay = 300, initialDelay = 60,
            lockWaitTime = 1, lockLeaseTime = 600, timeUnit = TimeUnit.SECONDS)
    public JobResult syncRunningInstances() {
        // 定时任务无登录上下文：跨租户取「存在审批中实例」的租户，避免被隔离过滤成 tenant_id = -1
        List<Long> tenantIds = CrossTenantQuery.call(() -> instanceMapper.selectList(
                        new QueryWrapper<Instance>()
                                .select("DISTINCT tenant_id")
                                .eq("status", Instance.Status.RUNNING.name()))
                .stream()
                .map(Instance::getTenantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        if (tenantIds.isEmpty()) {
            cursors.clear();
            return result(0, 0, 0);
        }
        // 已无审批中实例的租户不再保留游标，避免长期运行后无界残留
        cursors.keySet().removeIf(id -> !tenantIds.contains(id));
        int scanned = 0;
        int finished = 0;
        int failed = 0;
        for (Long tenantId : tenantIds) {
            try {
                // 切换租户上下文：后续查询/写入（含引擎相关业务表）才会落到该租户
                DataIsolationContext.init(tenantId);
                TenantStat stat = syncTenant(tenantId);
                scanned += stat.scanned();
                finished += stat.finished();
                failed += stat.failed();
            } catch (Exception e) {
                // 单租户失败不影响其余租户
                failed++;
                log.warn("[flow] 租户 {} 运行时状态补偿失败", tenantId, e);
            } finally {
                DataIsolationContext.clear();
            }
        }
        return result(scanned, finished, failed);
    }

    /**
     * 单个租户的一批实例：按游标取一页处理，处理完游标前移；已扫到末尾则归零
     */
    private TenantStat syncTenant(Long tenantId) {
        long cursor = cursors.getOrDefault(tenantId, 0L);
        List<InstanceService.InstanceDTO> instances = instanceService.list(InstanceService.ListReq.builder()
                .status(Instance.Status.RUNNING)
                .idGt(cursor)
                .limitSize(BATCH_SIZE)
                .orderByAsc(List.of(Instance::getId))
                .build());
        if (instances.isEmpty()) {
            // 该租户本轮已扫到末尾，下轮从头开始
            cursors.put(tenantId, 0L);
            return new TenantStat(0, 0, 0);
        }
        int finished = 0;
        int failed = 0;
        for (InstanceService.InstanceDTO instance : instances) {
            cursors.put(tenantId, instance.getId());
            try {
                if (syncExecutor.sync(instance)) {
                    finished++;
                }
            } catch (Exception e) {
                // 单实例失败不影响同批其余实例
                failed++;
                log.warn("[flow] 实例 {}（租户 {}）运行时状态补偿失败", instance.getId(), tenantId, e);
            }
        }
        return new TenantStat(instances.size(), finished, failed);
    }

    /** 单租户一批扫描的统计 */
    private record TenantStat(int scanned, int finished, int failed) {
    }

    /** 任务执行结果（写入 job_log.result）+ 指标上报 */
    private JobResult result(int scanned, int finished, int failed) {
        metrics.recordJob(scanned, finished, failed);
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("scanned", scanned, "finished", finished, "failed", failed))
                .build();
    }
}
