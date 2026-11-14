package io.zz.flow.instance.runtime;

import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.FlowInstanceChangedPayload;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.event.IEventCode;
import io.zz.support.event.producer.EventProducer;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 引擎事件监听（只登记、不依赖业务 bean）：类型过滤、去重、drain 清空、空白 pid 忽略，
 * 以及定时 {@link FlowableInstanceEventListener#flush()} 的合并发布 / 失败退避重投。
 */
class FlowableInstanceEventListenerTest {

    private static FlowableInstanceEventListener listener() {
        return new FlowableInstanceEventListener(new FlowRuntimeMetrics(), mock(EventProducer.class));
    }

    @Test
    void shouldRegisterWatchedEvent() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        assertEquals(1, listener.pendingSize());
    }

    @Test
    void shouldDeduplicateSameProcessInstance() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.TASK_COMPLETED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.ACTIVITY_COMPLETED, "p1"));
        assertEquals(1, listener.pendingSize());
    }

    @Test
    void shouldIgnoreUnwatchedEventType() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.ENTITY_CREATED, "p1"));
        assertEquals(0, listener.pendingSize());
    }

    @Test
    void shouldIgnoreBlankProcessInstanceId() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.TIMER_FIRED, "  "));
        listener.onEvent(event(FlowableEngineEventType.PROCESS_COMPLETED, null));
        assertEquals(0, listener.pendingSize());
    }

    @Test
    void shouldTrackMultipleProcessInstances() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.PROCESS_COMPLETED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.TIMER_FIRED, "p2"));
        assertEquals(2, listener.pendingSize());
    }

    @Test
    void drainShouldReturnAndClearPending() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p2"));

        var drained = listener.drain();
        assertEquals(2, drained.size());
        assertEquals(0, listener.pendingSize());

        // 消费后新登记的事件留在下一轮
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p3"));
        assertEquals(1, listener.drain().size());
    }

    @Test
    void drainShouldReturnEmptyWhenNothingPending() {
        FlowableInstanceEventListener listener = listener();
        assertEquals(0, listener.drain().size());
    }

    @Test
    void registerShouldRequeueFailedPublication() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        assertEquals(1, listener.drain().size());

        // 发布失败回灌后，下一轮还能取到
        listener.register("p1");
        assertEquals(1, listener.drain().size());
    }

    @Test
    void registerShouldIgnoreBlankProcessInstanceId() {
        FlowableInstanceEventListener listener = listener();
        listener.register(null);
        listener.register("  ");
        assertEquals(0, listener.pendingSize());
    }

    @Test
    void shouldMergeEventTypesOfSameInstance() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.ACTIVITY_COMPLETED, "p1"));

        List<FlowableInstanceEventListener.PendingSignal> drained = listener.drain();
        assertEquals(1, drained.size());
        assertEquals(2, drained.get(0).typeList().size());
        assertEquals("p1", drained.get(0).getProcessInstanceId());
    }

    @Test
    void shouldBackoffAndEventuallyDropFailedSignal() {
        FlowableInstanceEventListener listener = listener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        FlowableInstanceEventListener.PendingSignal signal = listener.drain().get(0);

        listener.requeue(signal);
        // 退避期间不重复取出，避免 broker 不可用时每 1s 全量重投
        assertEquals(0, listener.drain().size());
        assertEquals(1, listener.pendingSize());

        signal.setNextAttemptAt(0);
        assertEquals(1, listener.drain().size());
    }

    // ===== flush 发布（原 FlowableInstanceEventPublisher 用例迁移）=====

    @Test
    void flushShouldSendOneEventPerPendingInstance() {
        EventProducer producer = mock(EventProducer.class);
        FlowableInstanceEventListener listener =
                new FlowableInstanceEventListener(new FlowRuntimeMetrics(), producer);
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p2"));

        listener.flush();

        verify(producer, times(2)).send(eq(FlowEventCode.FLOW_INSTANCE_CHANGED), any(Serializable.class));
    }

    @Test
    void flushShouldCarryTenantEventTypesAndOccurrenceTime() {
        EventProducer producer = mock(EventProducer.class);
        FlowableInstanceEventListener listener =
                new FlowableInstanceEventListener(new FlowRuntimeMetrics(), producer);
        DataIsolationContext.init(9L);
        try {
            listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        } finally {
            DataIsolationContext.clear();
        }

        listener.flush();

        var captor = org.mockito.ArgumentCaptor.forClass(Serializable.class);
        verify(producer).send(eq(FlowEventCode.FLOW_INSTANCE_CHANGED), captor.capture());
        FlowInstanceChangedPayload sent = (FlowInstanceChangedPayload) captor.getValue();
        assertEquals(Long.valueOf(9L), sent.getTenantId());
        assertEquals(List.of("TASK_CREATED"), sent.getEventTypes());
        assertTrue(sent.getOccurredAt() > 0);
    }

    @Test
    void flushShouldNotSendWhenNothingPending() {
        EventProducer producer = mock(EventProducer.class);
        FlowableInstanceEventListener listener =
                new FlowableInstanceEventListener(new FlowRuntimeMetrics(), producer);

        listener.flush();

        verify(producer, never()).send(any(IEventCode.class), any(Serializable.class));
    }

    @Test
    void flushShouldRequeueWhenSendFails() {
        EventProducer producer = mock(EventProducer.class);
        doThrow(new RuntimeException("send failed"))
                .when(producer).send(any(IEventCode.class), any(Serializable.class));
        FlowableInstanceEventListener listener =
                new FlowableInstanceEventListener(new FlowRuntimeMetrics(), producer);
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));

        listener.flush();

        // 发送失败应有信号回灌，仍在待发布集合中
        assertEquals(1, listener.pendingSize());
    }

    private static FlowableEngineEvent event(FlowableEngineEventType type, String processInstanceId) {
        FlowableEngineEvent event = mock(FlowableEngineEvent.class);
        when(event.getType()).thenReturn(type);
        when(event.getProcessInstanceId()).thenReturn(processInstanceId);
        return event;
    }
}
