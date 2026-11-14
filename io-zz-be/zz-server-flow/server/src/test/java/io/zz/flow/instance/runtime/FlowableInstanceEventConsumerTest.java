package io.zz.flow.instance.runtime;

import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.isolation.DataIsolationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 引擎事件消费端：从监听器 drain 出引擎实例后，按租户上下文同步（含终态跳过、未知实例忽略、上下文清理）。
 */
class FlowableInstanceEventConsumerTest {

    @AfterEach
    void clearContext() {
        DataIsolationContext.clear();
    }

    @Test
    void shouldSyncRunningInstanceUnderItsTenant() {
        FlowableInstanceEventListener listener = mock(FlowableInstanceEventListener.class);
        when(listener.drain()).thenReturn(List.of("p1"));
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(9L)));
        when(instanceService.list(any(InstanceService.ListReq.class))).thenAnswer(invocation -> {
            // 同步前必须已切到实例所属租户
            assertEquals(9L, DataIsolationContext.getTenant().getTenantId());
            InstanceService.InstanceDTO dto = new InstanceService.InstanceDTO();
            dto.setId(1L);
            dto.setTenantId(9L);
            dto.setStatus(Instance.Status.RUNNING);
            dto.setFlowableProcessInstanceId("p1");
            return List.of(dto);
        });

        new FlowableInstanceEventConsumer(listener, instanceService, instanceMapper, executor).flush();

        verify(instanceMapper, times(1)).selectList(any());
        verify(executor, times(1)).sync(any(Instance.class));
        verify(instanceService).list(any(InstanceService.ListReq.class));
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldSkipFinishedInstance() {
        FlowableInstanceEventListener listener = mock(FlowableInstanceEventListener.class);
        when(listener.drain()).thenReturn(List.of("p3"));
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(9L)));
        when(instanceService.list(any(InstanceService.ListReq.class))).thenAnswer(invocation -> {
            InstanceService.InstanceDTO dto = new InstanceService.InstanceDTO();
            dto.setId(3L);
            dto.setTenantId(9L);
            dto.setStatus(Instance.Status.APPROVED);
            dto.setFlowableProcessInstanceId("p3");
            return List.of(dto);
        });

        new FlowableInstanceEventConsumer(listener, instanceService, instanceMapper, executor).flush();

        // 已终态：业务路径已收尾，不再重复同步
        verify(executor, never()).sync(any());
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldIgnoreUnknownProcessInstance() {
        FlowableInstanceEventListener listener = mock(FlowableInstanceEventListener.class);
        when(listener.drain()).thenReturn(List.of("p2"));
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of());

        new FlowableInstanceEventConsumer(listener, instanceService, instanceMapper, executor).flush();

        verify(executor, never()).sync(any());
        verify(instanceService, never()).list(any(InstanceService.ListReq.class));
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldProcessEachDrainedInstance() {
        FlowableInstanceEventListener listener = mock(FlowableInstanceEventListener.class);
        when(listener.drain()).thenReturn(List.of("p1", "p2"));
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any()))
                .thenReturn(List.of(tenantRow(9L)), List.of(tenantRow(10L)));
        when(instanceService.list(any(InstanceService.ListReq.class))).thenAnswer(invocation -> {
            long tenantId = DataIsolationContext.getTenant().getTenantId();
            InstanceService.InstanceDTO dto = new InstanceService.InstanceDTO();
            dto.setId(tenantId);
            dto.setTenantId(tenantId);
            dto.setStatus(Instance.Status.RUNNING);
            return List.of(dto);
        });

        new FlowableInstanceEventConsumer(listener, instanceService, instanceMapper, executor).flush();

        verify(executor, times(2)).sync(any());
        assertNull(DataIsolationContext.getTenant());
    }

    /** 跨租户定位查询只带回 tenant_id 的行 */
    private static Instance tenantRow(Long tenantId) {
        Instance instance = new Instance();
        instance.setTenantId(tenantId);
        return instance;
    }
}
