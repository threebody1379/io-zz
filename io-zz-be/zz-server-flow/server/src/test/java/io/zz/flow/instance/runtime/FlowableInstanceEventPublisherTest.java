package io.zz.flow.instance.runtime;

import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.FlowInstanceChangedPayload;
import io.zz.support.event.IEventCode;
import io.zz.support.event.producer.EventProducer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.Serializable;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 引擎事件发布端：drain → 每个引擎实例一条事件、空轮不发送、发送失败回灌重投。
 */
class FlowableInstanceEventPublisherTest {

    @Test
    void shouldSendOneEventPerDrainedInstance() {
        FlowableInstanceEventListener listener = mock(FlowableInstanceEventListener.class);
        when(listener.drain()).thenReturn(List.of("p1", "p2"));
        EventProducer eventProducer = mock(EventProducer.class);

        new FlowableInstanceEventPublisher(listener, eventProducer).flush();

        ArgumentCaptor<Serializable> payloads = ArgumentCaptor.forClass(Serializable.class);
        verify(eventProducer, times(2)).send(eq(FlowEventCode.FLOW_INSTANCE_CHANGED), payloads.capture());
        assertEquals("p1", ((FlowInstanceChangedPayload) payloads.getAllValues().get(0)).getProcessInstanceId());
        assertEquals("p2", ((FlowInstanceChangedPayload) payloads.getAllValues().get(1)).getProcessInstanceId());
    }

    @Test
    void shouldNotSendWhenNothingDrained() {
        FlowableInstanceEventListener listener = mock(FlowableInstanceEventListener.class);
        when(listener.drain()).thenReturn(List.of());
        EventProducer eventProducer = mock(EventProducer.class);

        new FlowableInstanceEventPublisher(listener, eventProducer).flush();

        verify(eventProducer, never()).send(any(IEventCode.class), any(Serializable.class));
    }

    @Test
    void shouldRequeueInstanceWhenSendFails() {
        FlowableInstanceEventListener listener = mock(FlowableInstanceEventListener.class);
        when(listener.drain()).thenReturn(List.of("p1"));
        EventProducer eventProducer = mock(EventProducer.class);
        doThrow(new RuntimeException("send failed"))
                .when(eventProducer).send(any(IEventCode.class), any(Serializable.class));

        new FlowableInstanceEventPublisher(listener, eventProducer).flush();

        verify(listener).register("p1");
    }
}
