package io.zz.flow.instance.runtime;

import org.flowable.common.engine.api.delegate.event.FlowableEngineEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 引擎事件监听（只登记、不依赖业务 bean）：类型过滤、去重、drain 清空、空白 pid 忽略。
 */
class FlowableInstanceEventListenerTest {

    @Test
    void shouldRegisterWatchedEvent() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        assertEquals(1, listener.pendingSize());
    }

    @Test
    void shouldDeduplicateSameProcessInstance() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.TASK_COMPLETED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.ACTIVITY_COMPLETED, "p1"));
        assertEquals(1, listener.pendingSize());
    }

    @Test
    void shouldIgnoreUnwatchedEventType() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        listener.onEvent(event(FlowableEngineEventType.ENTITY_CREATED, "p1"));
        assertEquals(0, listener.pendingSize());
    }

    @Test
    void shouldIgnoreBlankProcessInstanceId() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        listener.onEvent(event(FlowableEngineEventType.TIMER_FIRED, "  "));
        listener.onEvent(event(FlowableEngineEventType.PROCESS_COMPLETED, null));
        assertEquals(0, listener.pendingSize());
    }

    @Test
    void shouldTrackMultipleProcessInstances() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        listener.onEvent(event(FlowableEngineEventType.PROCESS_COMPLETED, "p1"));
        listener.onEvent(event(FlowableEngineEventType.TIMER_FIRED, "p2"));
        assertEquals(2, listener.pendingSize());
    }

    @Test
    void drainShouldReturnAndClearPending() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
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
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        assertEquals(0, listener.drain().size());
    }

    @Test
    void registerShouldRequeueFailedPublication() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        listener.onEvent(event(FlowableEngineEventType.TASK_CREATED, "p1"));
        assertEquals(1, listener.drain().size());

        // 发布失败回灌后，下一轮还能取到
        listener.register("p1");
        assertEquals(1, listener.drain().size());
    }

    @Test
    void registerShouldIgnoreBlankProcessInstanceId() {
        FlowableInstanceEventListener listener = new FlowableInstanceEventListener();
        listener.register(null);
        listener.register("  ");
        assertEquals(0, listener.pendingSize());
    }

    private static FlowableEngineEvent event(FlowableEngineEventType type, String processInstanceId) {
        FlowableEngineEvent event = mock(FlowableEngineEvent.class);
        when(event.getType()).thenReturn(type);
        when(event.getProcessInstanceId()).thenReturn(processInstanceId);
        return event;
    }
}
