package io.zz.flow.instance.runtime;

import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.web.WebOperator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 超时任务：按实例去重后走 TIMEOUT 动作，并在结束时清理租户上下文。 */
class InstanceTimeoutJobTest {

    @AfterEach
    void clearContext() {
        DataIsolationContext.clear();
    }

    @Test
    void shouldDispatchTimeoutOncePerInstance() {
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(9L)));
        // 先构造 DTO，避免在 stubbing 过程中嵌套 mock 造成 UnfinishedStubbing
        List<InstanceTaskService.InstanceTaskDTO> pendings =
                List.of(pending(1L), pending(1L), pending(2L));
        when(taskService.list(any(InstanceTaskService.ListReq.class))).thenReturn(pendings);

        new InstanceTimeoutJob(instanceMapper, taskService, new FlowRuntimeMetrics()).scanTimeoutTasks();

        ArgumentCaptor<InstanceTaskService.ProcessReq> reqs =
                ArgumentCaptor.forClass(InstanceTaskService.ProcessReq.class);
        verify(taskService, times(2)).process(reqs.capture());
        assertEquals(2, reqs.getAllValues().size());
        for (InstanceTaskService.ProcessReq req : reqs.getAllValues()) {
            assertEquals(InstanceTaskProcessor.Action.TIMEOUT, req.getAction());
            assertEquals(WebOperator.SYS, req.getOperator());
        }
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldDoNothingWithoutPendingTasks() {
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(9L)));
        when(taskService.list(any(InstanceTaskService.ListReq.class))).thenReturn(List.of());

        new InstanceTimeoutJob(instanceMapper, taskService, new FlowRuntimeMetrics()).scanTimeoutTasks();

        verify(taskService, times(0)).process(any());
    }

    private static InstanceTaskService.InstanceTaskDTO pending(Long instanceId) {
        InstanceTaskService.InstanceTaskDTO dto = mock(InstanceTaskService.InstanceTaskDTO.class);
        when(dto.getInstanceId()).thenReturn(instanceId);
        return dto;
    }

    private static Instance tenantRow(Long tenantId) {
        Instance instance = new Instance();
        instance.setTenantId(tenantId);
        return instance;
    }
}
