package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 审批超时专用任务：把 TIMEOUT 从「每个实例每轮全量同步」里摘出来。
 * <p>
 * 超时是时间驱动而非状态驱动，引擎不会在到点那一刻发事件，因此不能靠事件链路替代；
 * 本任务只查「创建已超过最小限时窗口的 PENDING 待办」，按实例去重后走
 * {@code InstanceTaskService#process(TIMEOUT)}（与人工办理共用会签阈值与留痕），
 * 由 {@code TimeoutTaskProcessor} 精确判定各节点 deadline，天然幂等。
 * <p>
 * 与 {@link InstanceRuntimeSyncJob}（低频全量兜底）双链路覆盖，后者仍会做一次 TIMEOUT。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceTimeoutJob {

    /** 最小限时单位为分钟，创建不足 1 分钟的待办不可能超时，直接排除 */
    private static final int MIN_TIMEOUT_MINUTES = 1;

    /** 单租户单轮扫描的待办数上限 */
    private static final int BATCH_SIZE = 500;

    private final InstanceMapper instanceMapper;
    private final InstanceTaskService instanceTaskService;
    private final FlowRuntimeMetrics metrics;

    @JobWatcher(name = "flow-instance-timeout", fixedDelay = 30, initialDelay = 30,
            lockWaitTime = 1, lockLeaseTime = 300, timeUnit = TimeUnit.SECONDS)
    public JobResult scanTimeoutTasks() {
        List<Long> tenantIds = CrossTenantQuery.call(() -> instanceMapper.selectList(
                        new QueryWrapper<Instance>()
                                .select("DISTINCT tenant_id")
                                .eq("status", Instance.Status.RUNNING.name()))
                .stream()
                .map(Instance::getTenantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        int candidates = 0;
        int failed = 0;
        for (Long tenantId : tenantIds) {
            try {
                DataIsolationContext.init(tenantId);
                TenantStat stat = scanTenant(tenantId);
                candidates += stat.candidates();
                failed += stat.failed();
            } catch (Exception e) {
                failed++;
                log.warn("[flow] 租户 {} 审批超时扫描失败", tenantId, e);
            } finally {
                DataIsolationContext.clear();
            }
        }
        metrics.recordTimeout(candidates);
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("timeoutCandidates", candidates, "failed", failed))
                .build();
    }

    /** 单租户：查超过最小限时窗口的待办 → 实例去重 → 逐个走 TIMEOUT 动作 */
    private TenantStat scanTenant(Long tenantId) {
        List<InstanceTaskService.InstanceTaskDTO> pendings = instanceTaskService.list(
                InstanceTaskService.ListReq.builder()
                        .status(InstanceTask.Status.PENDING)
                        .createTimeLt(LocalDateTime.now().minusMinutes(MIN_TIMEOUT_MINUTES))
                        .limitSize(BATCH_SIZE)
                        .build());
        if (CollectionUtils.isEmpty(pendings)) {
            return new TenantStat(0, 0);
        }
        Set<Long> instanceIds = new LinkedHashSet<>();
        for (InstanceTaskService.InstanceTaskDTO pending : pendings) {
            if (pending.getInstanceId() != null) {
                instanceIds.add(pending.getInstanceId());
            }
        }
        int failed = 0;
        for (Long instanceId : instanceIds) {
            try {
                instanceTaskService.process(InstanceTaskService.ProcessReq.builder()
                        .action(InstanceTaskProcessor.Action.TIMEOUT)
                        .instanceId(instanceId)
                        .operator(WebOperator.SYS)
                        .build());
            } catch (Exception e) {
                failed++;
                log.warn("[flow] 实例 {}（租户 {}）超时处理失败", instanceId, tenantId, e);
            }
        }
        return new TenantStat(instanceIds.size(), failed);
    }

    private record TenantStat(int candidates, int failed) {
    }
}
