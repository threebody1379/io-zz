package io.zz.flow.instance.event.outer.handler;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.event.outer.MdmEventCode;
import io.zz.flow.instance.event.outer.IamEventCode;
import io.zz.flow.instance.runtime.FlowRuntimeMetrics;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.EventHeaders;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * iam 组织 / 角色 / 用户变更的定点补偿：按事件所属租户重新对齐该租户审批中实例的待办。
 * <p>
 * 原来「组织调整后候选人重对齐」只能靠 {@code InstanceRuntimeSyncJob} 每轮全量扫描，
 * 事件化后改为按租户定点触发，全量扫描退化为低频兜底。
 * <p>
 * 边界（重要）：BPMN 里的审批人表达式在任务创建时求值，结果固化在引擎身份链接里；
 * 本处理器只保证「业务待办表」与「引擎当前身份链接」对齐，不会重新求值 iam 组织数据。
 * 若要让已生成任务跟着组织变更换人，需在引擎侧重建身份链接（后续扩展）。
 * <p>
 * 消费必须幂等：{@code reconcilePendingAssignees} 本身按候选人算 diff，重复投递不会重复写入。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IamOrgChangedHandler {

    /** 单租户单次处理上限，超出的实例仍由低频全量兜底覆盖 */
    private static final int MAX_INSTANCES = 1000;

    private final EventConsumer eventConsumer;
    private final InstanceService instanceService;
    private final FlowRuntimeMetrics metrics;

    @PostConstruct
    public void register() {
        for (IamEventCode code : IamEventCode.values()) {
            eventConsumer.registerHandler(code, this::onEvent, "onEvent@IamOrgChangedHandler");
        }
        // 组织与人员变更均由主数据域发布
        for (MdmEventCode code : MdmEventCode.values()) {
            eventConsumer.registerHandler(code, this::onEvent, "onEvent@IamOrgChangedHandler");
        }

    }

    public void onEvent(Event event, EventConsumer.Context context) {
        Long tenantId = tenantIdOf(context);
        if (tenantId == null) {
            // 事件未带租户：不做猜测性全租户扫描，交给兜底任务
            log.debug("[flow] iam 组织变更事件缺少租户信息，跳过定点对齐");
            return;
        }
        DataIsolationContext.init(tenantId);
        int handled = 0;
        int failed = 0;
        try {
            List<InstanceService.InstanceDTO> instances = instanceService.list(InstanceService.ListReq.builder()
                    .status(Instance.Status.RUNNING)
                    .limitSize(MAX_INSTANCES)
                    .build());
            for (InstanceService.InstanceDTO instance : instances) {
                try {
                    instanceService.reconcileTasks(instance, WebOperator.SYS);
                    handled++;
                } catch (Exception e) {
                    failed++;
                    log.warn("[flow] 租户 {} 实例 {} 组织变更对齐失败", tenantId, instance.getId(), e);
                }
            }
            metrics.recordOrgReconciled(handled);
            if (!CollectionUtils.isEmpty(instances)) {
                log.info("[flow] iam 组织变更事件定向对齐：tenant={}, instances={}, failed={}",
                        tenantId, instances.size(), failed);
            }
        } catch (Exception e) {
            log.warn("[flow] 租户 {} 组织变更事件处理失败", tenantId, e);
        } finally {
            DataIsolationContext.clear();
        }
    }

    /** 租户优先取事件头（iam 发送时由框架自动写入），缺失时忽略本条事件 */
    private Long tenantIdOf(EventConsumer.Context context) {
        if (context == null || context.getHeaders() == null) {
            return null;
        }
        byte[] value = context.getHeaders().get(EventHeaders.TENANT_ID);
        if (value == null || value.length == 0) {
            return null;
        }
        try {
            return Long.valueOf(new String(value, StandardCharsets.UTF_8));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
