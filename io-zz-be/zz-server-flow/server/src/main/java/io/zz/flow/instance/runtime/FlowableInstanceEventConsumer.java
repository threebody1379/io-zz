package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.FlowInstanceChangedPayload;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 流程运行时事件消费端：订阅 {@link FlowEventCode#FLOW_INSTANCE_CHANGED}，按引擎实例同步待办 / 抄送 / 终态。
 * <p>
 * 与 {@link FlowableInstanceEventListener} 分离的原因：监听器在引擎构建阶段就要注册，不能依赖任何业务
 * bean（否则与 {@code ProcessEngine} 形成循环依赖）；本消费端是普通 {@code @Component}，在引擎就绪后
 * 才注册 handler，可以安全依赖 {@code InstanceMapper} / {@code InstanceService} / {@link RuntimeSyncExecutor}。
 * <p>
 * 设计要点：
 * 1. 事件由 {@link FlowableInstanceEventPublisher} 在引擎事务提交后发出，消费时可安全读写引擎与业务表；
 * 2. 消息只带引擎实例ID，租户按该 ID 跨租户反查后再切上下文；具体变更由引擎权威状态决定，
 *    因此重复投递 / 乱序都可幂等重放（切 ROCKETMQ 后建议以 processInstanceId 作 shardingKey）；
 * 3. 失败只告警，30s 全量补偿（{@link InstanceRuntimeSyncJob}）覆盖消息丢失、服务重启、消费失败；
 *    当前 {@code event-supplier=ROCKETMQ}，消息由 broker 持久化，兜底仍作为最后防线。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlowableInstanceEventConsumer {

    private final EventConsumer eventConsumer;
    private final InstanceService instanceService;
    private final InstanceMapper instanceMapper;
    private final RuntimeSyncExecutor syncExecutor;

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(FlowEventCode.FLOW_INSTANCE_CHANGED,
                this::onEvent, "onEvent@FlowableInstanceEventConsumer");
    }

    /** 单个同步信号：解析事件体后复用原有同步逻辑（幂等）。 */
    public void onEvent(Event event, EventConsumer.Context context) {
        FlowInstanceChangedPayload payload = event.normalize(FlowInstanceChangedPayload.class);
        if (payload != null) {
            syncOne(payload.getProcessInstanceId());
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
