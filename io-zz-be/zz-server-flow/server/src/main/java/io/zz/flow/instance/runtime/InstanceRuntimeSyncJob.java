package io.zz.flow.instance.runtime;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 流程运行时补偿任务：延迟器（定时器）到点后的待办与终态补齐。
 * <p>
 * 延迟器编译为 BPMN 定时器中间捕获事件，到点由 Flowable 异步执行器推进流程；该推进不经过业务接口，
 * 因此不会触发待办/抄送同步，流程走完也不会回填实例终态。这里按固定间隔扫描「审批中」的实例：
 * 1. 引擎实例仍在运行：同步活跃任务为待办、同步已流经抄送节点（均按 flowableTaskId 幂等）；
 * 2. 引擎实例已结束：回填终态（自动驳回 → REJECTED，正常走完 → APPROVED）。
 * <p>
 * 采用 id 游标轮转扫描，扫到末尾后回到起点，避免固定窗口下老实例永远轮不到；
 * 若无延迟器/其他异步节点，扫描到的实例在同步时均为空操作。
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
    private final ProcessRuntimeGateway runtimeGateway;

    /** 扫描游标：上次处理到的实例 id（0 表示从头开始） */
    private final AtomicLong cursor = new AtomicLong(0L);

    /**
     * 每 30 秒补偿一次（首次延迟 30 秒避开启动期）；锁等待 1 秒拿不到即跳过本轮
     */
    @JobWatcher(name = "flow-runtime-sync", fixedDelay = 30, initialDelay = 30,
            lockWaitTime = 1, lockLeaseTime = 300, timeUnit = TimeUnit.SECONDS)
    public JobResult syncRunningInstances() {
        List<InstanceService.InstanceDTO> instances = instanceService.list(InstanceService.ListReq.builder()
                .status(Instance.Status.RUNNING)
                .idGt(cursor.get())
                .limitSize(BATCH_SIZE)
                .orderByAsc(List.of(Instance::getId))
                .build());
        if (instances.isEmpty()) {
            // 本轮已扫到末尾，下轮从头开始
            cursor.set(0L);
            return result(0, 0, 0);
        }
        int finished = 0;
        int failed = 0;
        for (InstanceService.InstanceDTO instance : instances) {
            cursor.set(instance.getId());
            try {
                if (syncOne(instance)) {
                    finished++;
                }
            } catch (Exception e) {
                // 单实例失败不影响同批其余实例
                failed++;
                log.warn("[flow] 实例 {} 运行时状态补偿失败", instance.getId(), e);
            }
        }
        return result(instances.size(), finished, failed);
    }

    /**
     * 同步单个实例的待办/抄送，并在引擎实例已结束时回填终态
     *
     * @return 本次是否回填了终态
     */
    private boolean syncOne(Instance instance) {
        Long instanceId = instance.getId();
        String processInstanceId = instance.getFlowableProcessInstanceId();
        if (StringUtils.isBlank(processInstanceId)) {
            return false;
        }
        boolean alive = runtimeGateway.isAlive(processInstanceId);
        if (alive) {
            instanceService.syncTasks(instanceId, WebOperator.SYS);
        }
        instanceService.syncCcs(instanceId, WebOperator.SYS);
        if (alive) {
            return false;
        }
        Instance.Status status = runtimeGateway.isAutoRefused(processInstanceId)
                ? Instance.Status.REJECTED
                : Instance.Status.APPROVED;
        instanceService.finish(instanceId, status, WebOperator.SYS);
        log.info("[flow] 实例 {}（引擎实例 {}）已结束，回填终态 {}", instanceId, processInstanceId, status);
        return true;
    }

    /** 任务执行结果（写入 job_log.result） */
    private JobResult result(int scanned, int finished, int failed) {
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("scanned", scanned, "finished", finished, "failed", failed))
                .build();
    }
}
