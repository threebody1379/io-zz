package io.zz.flow.instance.event.outer.handler;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.event.outer.IamEventCode;
import io.zz.flow.instance.event.outer.MdmEventCode;
import io.zz.flow.instance.runtime.FlowRuntimeMetrics;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.EventHandler;
import io.zz.support.event.EventHeaders;
import io.zz.support.event.IEventCode;
import io.zz.support.event.consumer.EventConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** iam 组织变更事件：事件码带 iam-server 服务名，按事件头租户定点对齐并清理上下文。 */
class IamOrgChangedHandlerTest {

    @AfterEach
    void clearContext() {
        DataIsolationContext.clear();
    }

    @Test
    void shouldRegisterEveryIamEventCode() {
        EventConsumer eventConsumer = mock(EventConsumer.class);

        handler(eventConsumer, mock(InstanceService.class)).register();

        verify(eventConsumer, times(IamEventCode.values().length + MdmEventCode.values().length))
                .registerHandler(any(IEventCode.class), any(EventHandler.class), anyString());
        verify(eventConsumer).registerHandler(eq(MdmEventCode.ORG_UPSERTED),
                any(EventHandler.class), eq("onEvent@IamOrgChangedHandler"));
    }

    @Test
    void shouldReconcileRunningInstancesUnderEventTenant() {
        EventConsumer eventConsumer = mock(EventConsumer.class);
        InstanceService instanceService = mock(InstanceService.class);
        when(instanceService.list(any(InstanceService.ListReq.class)))
                .thenReturn(List.of(running(1L), running(2L)));

        handler(eventConsumer, instanceService).onEvent(event(), context(Map.of(
                EventHeaders.TENANT_ID, "9".getBytes(StandardCharsets.UTF_8))));

        ArgumentCaptor<Instance> instCap = ArgumentCaptor.forClass(Instance.class);
        verify(instanceService, times(2)).reconcileTasks(instCap.capture(), eq(WebOperator.SYS));
        assertEquals(Set.of(1L, 2L),
                instCap.getAllValues().stream().map(Instance::getId).collect(Collectors.toSet()));
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldIgnoreEventWithoutTenant() {
        EventConsumer eventConsumer = mock(EventConsumer.class);
        InstanceService instanceService = mock(InstanceService.class);

        handler(eventConsumer, instanceService).onEvent(event(), context(Map.of()));

        verify(instanceService, never()).list(any(InstanceService.ListReq.class));
        verify(instanceService, never()).reconcileTasks(any(Instance.class), any());
        assertNull(DataIsolationContext.getTenant());
    }

    private static IamOrgChangedHandler handler(EventConsumer eventConsumer, InstanceService instanceService) {
        return new IamOrgChangedHandler(eventConsumer, instanceService, new FlowRuntimeMetrics());
    }

    private static Event event() {
        return Event.builder()
                .eventCode(MdmEventCode.ORG_UPSERTED.getEventCodeName())
                .data("{}")
                .build();
    }

    private static EventConsumer.Context context(Map<String, byte[]> headers) {
        return EventConsumer.Context.builder()
                .eventCode(MdmEventCode.ORG_UPSERTED)
                .headers(headers)
                .build();
    }

    private static InstanceService.InstanceDTO running(Long id) {
        InstanceService.InstanceDTO dto = new InstanceService.InstanceDTO();
        dto.setId(id);
        return dto;
    }
}
