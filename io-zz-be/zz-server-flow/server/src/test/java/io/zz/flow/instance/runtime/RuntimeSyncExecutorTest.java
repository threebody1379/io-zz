package io.zz.flow.instance.runtime;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 运行时同步执行器单测：引擎存活 / 已结束两条路径的编排。
 */
class RuntimeSyncExecutorTest {

    @Test
    void shouldReconcileAndSyncWhenEngineAlive() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        when(gateway.isAlive("p1")).thenReturn(true);

        boolean finished = new RuntimeSyncExecutor(instanceService, taskService, gateway)
                .sync(instance(1L, "p1"));

        assertFalse(finished);
        verify(instanceService).reconcileTasks(1L, WebOperator.SYS);
        ArgumentCaptor<InstanceTaskService.ProcessReq> timeoutReq =
                ArgumentCaptor.forClass(InstanceTaskService.ProcessReq.class);
        verify(taskService).process(timeoutReq.capture());
        assertEquals(InstanceTaskProcessor.Action.TIMEOUT, timeoutReq.getValue().getAction());
        assertEquals(Long.valueOf(1L), timeoutReq.getValue().getInstanceId());
        assertEquals(WebOperator.SYS, timeoutReq.getValue().getOperator());
        verify(instanceService).syncTasks(1L, WebOperator.SYS);
        verify(instanceService).syncCcs(1L, WebOperator.SYS);
        verify(instanceService, never()).finish(any(), any(), any());
    }

    @Test
    void shouldFinishApprovedWhenEngineEnded() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        when(gateway.isAlive("p1")).thenReturn(false);
        when(gateway.isAutoRefused("p1")).thenReturn(false);

        boolean finished = new RuntimeSyncExecutor(instanceService, taskService, gateway)
                .sync(instance(1L, "p1"));

        assertTrue(finished);
        verify(instanceService).finish(1L, Instance.Status.APPROVED, WebOperator.SYS);
        // 引擎已结束：不再对齐/生成待办，只补抄送
        verify(instanceService, never()).syncTasks(any(), any());
        verify(instanceService, never()).reconcileTasks(any(), any());
        verify(instanceService).syncCcs(1L, WebOperator.SYS);
    }

    @Test
    void shouldFinishRejectedWhenAutoRefused() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        when(gateway.isAlive("p1")).thenReturn(false);
        when(gateway.isAutoRefused("p1")).thenReturn(true);

        new RuntimeSyncExecutor(instanceService, taskService, gateway).sync(instance(1L, "p1"));

        verify(instanceService).finish(1L, Instance.Status.REJECTED, WebOperator.SYS);
    }

    @Test
    void shouldSkipWhenProcessInstanceIdMissing() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);

        boolean finished = new RuntimeSyncExecutor(instanceService, taskService, gateway)
                .sync(instance(1L, " "));

        assertFalse(finished);
        verifyNoInteractions(gateway, instanceService, taskService);
    }

    private static Instance instance(Long id, String processInstanceId) {
        Instance instance = new Instance();
        instance.setId(id);
        instance.setFlowableProcessInstanceId(processInstanceId);
        return instance;
    }
}
