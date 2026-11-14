package io.zz.flow.instance.runtime;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 运行时同步执行器：把「引擎侧自行推进」的实例补齐待办 / 抄送 / 终态。
 * <p>
 * 由两个入口复用（都保证幂等，可重复调用）：
 * 1. {@link InstanceRuntimeSyncJob}：30s 全量补偿（兜底，覆盖事件丢失 / 服务重启）；
 * 2. {@link FlowableInstanceEventConsumer}：引擎事件后 ~1s 内定点补偿（实时性），
 *    由 {@link FlowableInstanceEventListener} 监听事件后通过 {@link FlowableInstanceEventListener#drain()} 交其消费。
 * <p>
 * 调用方必须已经设置好租户上下文（{@code DataIsolationContext.init(tenantId)}），
 * 本类只做业务同步，不做租户切换。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RuntimeSyncExecutor {

    private final InstanceService instanceService;
    private final InstanceTaskService instanceTaskService;
    private final ProcessRuntimeGateway runtimeGateway;

    /**
     * 同步单个实例：引擎仍在运行则对齐待办、处理超时、同步新待办；引擎已结束则回填终态。
     *
     * @param instance 待同步实例
     * @return 本次是否回填了终态
     */
    public boolean sync(Instance instance) {
        Long instanceId = instance.getId();
        String processInstanceId = instance.getFlowableProcessInstanceId();
        if (StringUtils.isBlank(processInstanceId)) {
            // 历史脏数据：没有引擎实例ID，无法补偿，只告警避免每轮静默空扫
            log.warn("[flow] 实例 {} 缺少引擎流程实例ID，跳过运行时同步", instanceId);
            return false;
        }
        boolean alive = runtimeGateway.isAlive(processInstanceId);
        if (alive) {
            // 先按当前候选人对齐待办（组织变动补偿），再处理超时，最后同步新节点待办
            instanceService.reconcileTasks(instanceId, WebOperator.SYS);
            // 超时处理同样走任务动作分发，与人工办理共用会签阈值 / 办理留痕口径
            instanceTaskService.process(InstanceTaskService.ProcessReq.builder()
                    .action(InstanceTaskProcessor.Action.TIMEOUT)
                    .instanceId(instanceId)
                    .operator(WebOperator.SYS)
                    .build());
            instanceService.syncTasks(instanceId, WebOperator.SYS);
        }
        // 抄送按「已流经节点」幂等生成，引擎已结束也要补（终止前流经的抄送节点仍需可见）
        instanceService.syncCcs(instanceId, WebOperator.SYS);
        // 超时驳回 / 无人节点自动驳回都会在本轮终止实例，需重新判断
        if (runtimeGateway.isAlive(processInstanceId)) {
            return false;
        }
        Instance.Status status = runtimeGateway.isAutoRefused(processInstanceId)
                ? Instance.Status.REJECTED
                : Instance.Status.APPROVED;
        instanceService.finish(instanceId, status, WebOperator.SYS);
        log.info("[flow] 实例 {}（引擎实例 {}）已结束，回填终态 {}", instanceId, processInstanceId, status);
        return true;
    }
}
