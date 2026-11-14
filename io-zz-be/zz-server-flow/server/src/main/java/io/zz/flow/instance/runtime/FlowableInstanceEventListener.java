package io.zz.flow.instance.runtime;

import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flowable 引擎事件监听（只登记，不做业务处理）。
 * <p>
 * 需要它的原因：「定时器到点、自动通过节点、边界事件、终止事件」等推进发生在引擎异步线程里，
 * 不经过任何业务接口，原实现只能靠 30s 的 {@link InstanceRuntimeSyncJob} 轮询兜底，
 * 表现为延迟器到点后审批页最长 30s 看不到待办、流程走完 30s 内申请单还是「审批中」。
 * <p>
 * 设计约束：
 * 1. 本类**不依赖任何业务 bean**，因为它会在引擎构建阶段被注册进 {@code eventListeners}，
 *    依赖 {@code InstanceService} 会与 {@code ProcessEngine} 形成循环依赖；
 *    由 {@link FlowableInstanceEventPublisher} 取走 {@link #drain()} 并发布事件，
 *    再由 {@link FlowableInstanceEventConsumer} 消费事件完成同步；
 * 2. {@link #onEvent} 运行在引擎命令线程内（事务尚未提交），只登记 processInstanceId，
 *    不做查询/写库、不发消息，避免读到未提交数据或发出幽灵消息，也不阻塞引擎；
 * 3. 登记按引擎实例去重，多个事件（任务创建/完成/节点完成）在 1s 内只发布一次同步信号。
 */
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

    /** 待发布的引擎流程实例ID（去重） */
    private final Set<String> pending = ConcurrentHashMap.newKeySet();

    @Override
    public void onEvent(FlowableEvent event) {
        if (!(event.getType() instanceof FlowableEngineEventType type) || !WATCHED.contains(type)) {
            return;
        }
        if (!(event instanceof FlowableEngineEvent engineEvent)) {
            return;
        }
        register(engineEvent.getProcessInstanceId());
    }

    /** 登记待发布的引擎实例（发布失败时回灌重投也走这里） */
    public void register(String processInstanceId) {
        if (StringUtils.isNotBlank(processInstanceId)) {
            pending.add(processInstanceId);
        }
    }

    @Override
    public boolean isFailOnException() {
        // 登记失败不能影响引擎事务
        return false;
    }

    @Override
    public boolean isFireOnTransactionLifecycleEvent() {
        // 只在业务事件发生时登记，不参与事务提交 / 回滚的额外派发
        return false;
    }

    @Override
    public String getOnTransaction() {
        return null;
    }

    /**
     * 取出并清空待发布的引擎实例ID（由 {@link FlowableInstanceEventPublisher} 调用）
     *
     * @return 去重后的引擎流程实例ID；发布期间新登记的事件留在下一轮
     */
    public List<String> drain() {
        if (pending.isEmpty()) {
            return List.of();
        }
        List<String> processInstanceIds = new ArrayList<>();
        // 逐个原子移除：不能先快照再 removeAll，否则并发登记的新事件会被一并清掉却没被返回
        for (String processInstanceId : pending) {
            if (pending.remove(processInstanceId)) {
                processInstanceIds.add(processInstanceId);
            }
        }
        return processInstanceIds;
    }

    /** 待发布的引擎流程实例数（监控 / 单测用） */
    int pendingSize() {
        return pending.size();
    }
}
