package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 引擎事件消费端：把 {@link FlowableInstanceEventListener} 登记的引擎实例在本地调度线程上同步。
 * <p>
 * 与 {@link FlowableInstanceEventListener} 分离的原因：监听器在引擎构建阶段就要注册，不能依赖任何业务
 * bean（否则与 {@code ProcessEngine} 形成循环依赖）；本消费端是普通 {@code @Component}，在引擎就绪后
 * 才由调度线程调用，可以安全依赖 {@code InstanceMapper} / {@code InstanceService} / {@link RuntimeSyncExecutor}。
 * <p>
 * 设计要点：
 * 1. 消费在独立调度线程（{@code flowRuntimeScheduler}，见 {@link FlowableEventListenerConfig}）进行，
 *    与 30s 全量补偿（默认单线程调度）隔离，不会被长扫描堵住；
 * 2. 消费时引擎事务早已提交，可安全读写；按引擎实例反查租户 → 切上下文 → 复用幂等的运行时同步逻辑；
 * 3. 多节点部署时各节点只处理自己收到的事件，无需分布式锁；事件丢失由 30s 全量补偿兜底。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlowableInstanceEventConsumer {

    private final FlowableInstanceEventListener listener;
    private final InstanceService instanceService;
    private final InstanceMapper instanceMapper;
    private final RuntimeSyncExecutor syncExecutor;

    /**
     * 每 1s 消费一次登记：按引擎实例反查租户 → 切租户上下文 → 复用运行时同步逻辑（幂等）
     */
    @Scheduled(fixedDelay = 1000, scheduler = "flowRuntimeScheduler")
    public void flush() {
        for (String processInstanceId : listener.drain()) {
            syncOne(processInstanceId);
        }
    }

    /**
     * 单个引擎实例的同步（失败只告警，30s 全量补偿兜底）
     */
    private void syncOne(String processInstanceId) {
        Long tenantId = null;
        try {
            if (StringUtils.isBlank(processInstanceId)) {
                return;
            }
            // 引擎线程没有租户上下文：先跨租户按引擎实例ID反查租户，再切上下文读写业务表
            tenantId = CrossTenantQuery.call(() -> instanceMapper.selectList(new QueryWrapper<Instance>()
                            .select("tenant_id")
                            .eq("flowable_process_instance_id", processInstanceId)
                            .last("limit 1"))
                    .stream()
                    .map(Instance::getTenantId)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null));
            if (tenantId == null) {
                // 非本服务的引擎实例（同库多应用共用 ACT_* 时可能出现），忽略
                return;
            }
            DataIsolationContext.init(tenantId);
            instanceService.list(InstanceService.ListReq.builder()
                            .flowableProcessInstanceId(processInstanceId)
                            .build())
                    .stream()
                    // 已终态的实例由业务路径收尾，事件补偿只处理仍在审批中的
                    .filter(instance -> instance.getStatus() == Instance.Status.RUNNING)
                    .findFirst()
                    .ifPresent(syncExecutor::sync);
        } catch (Exception e) {
            log.warn("[flow] 引擎实例 {}（租户 {}）事件补偿失败", processInstanceId, tenantId, e);
        } finally {
            DataIsolationContext.clear();
        }
    }
}
