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
 * bean（否则与 {@code ProcessEngine} 形成循环依赖）；本消费端是普通 {@code @Component}。
 * <p>
 * 设计要点：
 * 1. 事件体带租户时直接切上下文，省掉跨租户反查；异步执行器产生的事件没有租户上下文才回退反查；
 * 2. 事件体里的事件类型只作为「同步范围提示」，具体变更仍由引擎权威状态决定，因此重复投递 / 乱序
 *    都可幂等重放；提示缺失或无法识别时退化为全量重放；
 * 3. 失败只告警并计入指标，低频全量补偿（{@link InstanceRuntimeSyncJob}）覆盖消息丢失 / 消费失败。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlowableInstanceEventConsumer {

    private final EventConsumer eventConsumer;
    private final InstanceService instanceService;
    private final InstanceMapper instanceMapper;
    private final RuntimeSyncExecutor syncExecutor;
    private final FlowRuntimeMetrics metrics;

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(FlowEventCode.FLOW_INSTANCE_CHANGED,
                this::onEvent, "onEvent@FlowableInstanceEventConsumer");
    }

    /** 单个同步信号：解析事件体后复用原有同步逻辑（幂等）。 */
    public void onEvent(Event event, EventConsumer.Context context) {
        long start = System.currentTimeMillis();
        try {
            FlowInstanceChangedPayload payload = event.normalize(FlowInstanceChangedPayload.class);
            if (payload != null) {
                RuntimeSyncExecutor.SyncHint hint =
                        RuntimeSyncExecutor.SyncHint.fromEventTypes(payload.getEventTypes());
                syncOne(payload, hint);
            }
            metrics.recordConsumed(System.currentTimeMillis() - start);
        } catch (Exception e) {
            metrics.recordConsumeFailed();
            log.warn("[flow] 运行时变更事件消费失败", e);
        }
    }

    /** 单个引擎实例的同步（失败只告警，全量补偿兜底） */
    private void syncOne(FlowInstanceChangedPayload payload, RuntimeSyncExecutor.SyncHint hint) {
        String processInstanceId = payload.getProcessInstanceId();
        Long tenantId = payload.getTenantId();
        try {
            if (StringUtils.isBlank(processInstanceId)) {
                return;
            }
            if (tenantId == null) {
                // 引擎异步线程没有租户上下文：跨租户按引擎实例ID反查后切上下文
                tenantId = resolveTenant(processInstanceId);
            }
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
                    .ifPresent(instance -> syncExecutor.sync(instance, hint));
        } finally {
            DataIsolationContext.clear();
        }
    }

    private Long resolveTenant(String processInstanceId) {
        return CrossTenantQuery.call(() -> instanceMapper.selectList(new QueryWrapper<Instance>()
                        .select("tenant_id")
                        .eq("flowable_process_instance_id", processInstanceId)
                        .last("limit 1"))
                .stream()
                .map(Instance::getTenantId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null));
    }
}
