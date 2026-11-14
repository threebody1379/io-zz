package io.zz.flow.instance.runtime;

import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.FlowInstanceChangedPayload;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 引擎事件发布端：把 {@link FlowableInstanceEventListener} 登记的引擎实例转换成事件发送出去。
 * <p>
 * 为什么不直接在监听器的 {@code onEvent} 里发：
 * 1. {@code onEvent} 跑在引擎命令线程且事务未提交，直接发会产生回滚事务的幽灵消息；
 *    发送失败还会进入引擎调用栈（{@code isFailOnException=false} 只保护 {@code onEvent} 本身）；
 * 2. 一次推进会触发多个引擎事件，直接发会产生多条消息；{@code Set} + 1s drain 合并为一条同步信号，
 *    也避免把发送 IO 放进引擎命令线程。
 * <p>
 * 注：监听器构建期注册只禁止注入 {@code InstanceService} 等业务 bean（会与 {@code ProcessEngine} 成环），
 * {@code EventProducer} 本身不依赖引擎，技术上可直接注入；这里不用它是为了上面的时机与去重语义。
 * <p>
 * 由引擎就绪后的普通 {@code @Component} 在独立调度线程上 drain → send，既不阻塞引擎，
 * 又天然落在引擎事务提交之后；事件框架默认走 {@code TransactionUtils.afterCommit}（无事务时立即发送）。
 * <p>
 * 当前 {@code event-supplier=ROCKETMQ}：消息由 broker 持久化，{@link InstanceRuntimeSyncJob}
 * 的 30s 全量补偿仍作为消息丢失 / 消费失败的兜底；消费端需保持幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlowableInstanceEventPublisher {

    private final FlowableInstanceEventListener listener;
    private final EventProducer eventProducer;

    /** 每 1s 发布一次登记：按引擎实例去重，多个事件只发一条同步信号。 */
    @Scheduled(fixedDelay = 1000, scheduler = "flowRuntimeScheduler")
    public void flush() {
        for (String processInstanceId : listener.drain()) {
            try {
                eventProducer.send(FlowEventCode.FLOW_INSTANCE_CHANGED,
                        FlowInstanceChangedPayload.builder()
                                .processInstanceId(processInstanceId)
                                .build());
            } catch (Exception e) {
                // 发送失败：回灌登记下一轮重投；最终一致性仍由 30s 全量补偿兜底
                listener.register(processInstanceId);
                log.warn("[flow] 引擎实例 {} 事件发布失败，已回灌待下轮重投", processInstanceId, e);
            }
        }
    }
}
