package io.zz.flow.instance.runtime;

import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.FlowInstanceChangedPayload;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.event.Event;
import io.zz.support.event.EventCode;
import io.zz.support.event.EventHandler;
import io.zz.support.event.consumer.DefaultEventConsumer;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.support.event.consumer.EventHandlerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 运行时事件消费端：handler 注册、按事件体反查租户同步（含终态跳过、未知实例忽略、上下文清理）、
 * 租户提示与事件类型提示的裁剪。
 */
class FlowableInstanceEventConsumerTest {

    @AfterEach
    void clearContext() {
        DataIsolationContext.clear();
    }

    @Test
    void shouldRegisterHandlerOnStartup() {
        EventConsumer eventConsumer = mock(EventConsumer.class);

        consumer(eventConsumer, mock(InstanceService.class), mock(InstanceMapper.class),
                mock(RuntimeSyncExecutor.class)).register();

        verify(eventConsumer).registerHandler(eq(FlowEventCode.FLOW_INSTANCE_CHANGED),
                any(EventHandler.class), eq("onEvent@FlowableInstanceEventConsumer"));
    }

    @Test
    void shouldSyncRunningInstanceUnderItsTenant() {
        EventConsumer eventConsumer = mock(EventConsumer.class);
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        AtomicReference<Long> tenantAtSync = new AtomicReference<>();
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(9L)));
        when(instanceService.list(any(InstanceService.ListReq.class))).thenAnswer(invocation -> {
            tenantAtSync.set(DataIsolationContext.getTenant().getTenantId());
            return List.of(runningInstance(1L, 9L, "p1"));
        });

        consumer(eventConsumer, instanceService, instanceMapper, executor).onEvent(event("p1", null, null), null);

        assertEquals(Long.valueOf(9L), tenantAtSync.get());
        verify(instanceMapper, times(1)).selectList(any());
        verify(executor, times(1)).sync(any(Instance.class), any(RuntimeSyncExecutor.SyncHint.class));
        verify(instanceService).list(any(InstanceService.ListReq.class));
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldUseTenantHintWithoutCrossTenantQuery() {
        EventConsumer eventConsumer = mock(EventConsumer.class);
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceService.list(any(InstanceService.ListReq.class)))
                .thenReturn(List.of(runningInstance(1L, 9L, "p1")));

        consumer(eventConsumer, instanceService, instanceMapper, executor)
                .onEvent(event("p1", 9L, List.of("TASK_CREATED")), null);

        verify(instanceMapper, never()).selectList(any());
        ArgumentCaptor<RuntimeSyncExecutor.SyncHint> hint =
                ArgumentCaptor.forClass(RuntimeSyncExecutor.SyncHint.class);
        verify(executor).sync(any(Instance.class), hint.capture());
        assertFalse(hint.getValue().isReconcile());
        assertFalse(hint.getValue().isTimeout());
        assertTrue(hint.getValue().isTasks());
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldSkipFinishedInstance() {
        EventConsumer eventConsumer = mock(EventConsumer.class);
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(9L)));
        when(instanceService.list(any(InstanceService.ListReq.class))).thenAnswer(invocation -> {
            InstanceService.InstanceDTO dto = runningInstance(3L, 9L, "p3");
            dto.setStatus(Instance.Status.APPROVED);
            return List.of(dto);
        });

        consumer(eventConsumer, instanceService, instanceMapper, executor)
                .onEvent(event("p3", null, null), null);

        verify(executor, never()).sync(any(), any());
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldIgnoreUnknownProcessInstance() {
        EventConsumer eventConsumer = mock(EventConsumer.class);
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of());

        consumer(eventConsumer, instanceService, instanceMapper, executor)
                .onEvent(event("p2", null, null), null);

        verify(executor, never()).sync(any(), any());
        verify(instanceService, never()).list(any(InstanceService.ListReq.class));
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldProcessEachEvent() {
        EventConsumer eventConsumer = mock(EventConsumer.class);
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any()))
                .thenReturn(List.of(tenantRow(9L)), List.of(tenantRow(10L)));
        when(instanceService.list(any(InstanceService.ListReq.class))).thenAnswer(invocation -> {
            long tenantId = DataIsolationContext.getTenant().getTenantId();
            return List.of(runningInstance(tenantId, tenantId, "p" + tenantId));
        });

        FlowableInstanceEventConsumer consumer =
                consumer(eventConsumer, instanceService, instanceMapper, executor);
        consumer.onEvent(event("p1", null, null), null);
        consumer.onEvent(event("p2", null, null), null);

        verify(executor, times(2)).sync(any(Instance.class), any(RuntimeSyncExecutor.SyncHint.class));
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldConsumeEventThroughLocalEventConsumer() {
        AppRuntime appRuntime = AppRuntime.builder()
                .servername("flow-server")
                .profiles(new String[0])
                .build();
        EventConsumer eventConsumer = DefaultEventConsumer.builder()
                .handlerRepository(EventHandlerRepository.builder().appRuntime(appRuntime).build())
                .build();
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(9L)));
        when(instanceService.list(any(InstanceService.ListReq.class)))
                .thenReturn(List.of(runningInstance(1L, 9L, "p1")));
        consumer(eventConsumer, instanceService, instanceMapper, executor).register();

        EventConsumer.Context context = EventConsumer.Context.builder()
                .eventCode(EventCode.builder()
                        .serverName("flow-server")
                        .eventName(FlowEventCode.FLOW_INSTANCE_CHANGED.getEventName())
                        .version(FlowEventCode.FLOW_INSTANCE_CHANGED.getVersion())
                        .build())
                .build();
        boolean handled = eventConsumer.onEvent(event("p1", null, null).toJsonString(), context);

        assertTrue(handled);
        verify(executor, times(1)).sync(any(Instance.class), any(RuntimeSyncExecutor.SyncHint.class));
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldSurviveLocalDeliveryJsonRoundTrip() {
        Event delivered = JsonUtil.toObject(event("p1", 9L, List.of("TASK_CREATED")).toJsonString(), Event.class);

        FlowInstanceChangedPayload payload = delivered.normalize(FlowInstanceChangedPayload.class);
        assertEquals("p1", payload.getProcessInstanceId());
        assertEquals(Long.valueOf(9L), payload.getTenantId());
        assertEquals(List.of("TASK_CREATED"), payload.getEventTypes());
    }

    private static FlowableInstanceEventConsumer consumer(EventConsumer eventConsumer,
                                                          InstanceService instanceService,
                                                          InstanceMapper instanceMapper,
                                                          RuntimeSyncExecutor executor) {
        return new FlowableInstanceEventConsumer(eventConsumer, instanceService, instanceMapper,
                executor, new FlowRuntimeMetrics());
    }

    private static Event event(String processInstanceId, Long tenantId, List<String> eventTypes) {
        return Event.builder()
                .eventCode(FlowEventCode.FLOW_INSTANCE_CHANGED.getEventCodeName())
                .data(FlowInstanceChangedPayload.builder()
                        .processInstanceId(processInstanceId)
                        .tenantId(tenantId)
                        .eventTypes(eventTypes)
                        .occurredAt(System.currentTimeMillis())
                        .build())
                .build();
    }

    private static InstanceService.InstanceDTO runningInstance(Long id, Long tenantId, String pid) {
        InstanceService.InstanceDTO dto = new InstanceService.InstanceDTO();
        dto.setId(id);
        dto.setTenantId(tenantId);
        dto.setStatus(Instance.Status.RUNNING);
        dto.setFlowableProcessInstanceId(pid);
        return dto;
    }

    /** 跨租户定位查询只带回 tenant_id 的行 */
    private static Instance tenantRow(Long tenantId) {
        Instance instance = new Instance();
        instance.setTenantId(tenantId);
        return instance;
    }
}
