package io.zz.flow.instance.runtime;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.lock.DistributedLock;
import io.zz.support.redis.lock.LockOptions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 运行时同步执行器单测：引擎存活 / 已结束两条路径的编排、事件提示裁剪、锁竞争跳过。
 */
class RuntimeSyncExecutorTest {

    @Test
    void shouldReconcileAndSyncWhenEngineAlive() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        when(gateway.isAlive("p1")).thenReturn(true);

        boolean finished = executor(instanceService, taskService, gateway)
                .sync(instance(1L, "p1"));

        assertFalse(finished);
        verify(instanceService).reconcileTasks(any(Instance.class), any());
        ArgumentCaptor<InstanceTaskService.ProcessReq> timeoutReq =
                ArgumentCaptor.forClass(InstanceTaskService.ProcessReq.class);
        verify(taskService).process(timeoutReq.capture());
        assertEquals(InstanceTaskProcessor.Action.TIMEOUT, timeoutReq.getValue().getAction());
        assertEquals(Long.valueOf(1L), timeoutReq.getValue().getInstanceId());
        assertEquals(WebOperator.SYS, timeoutReq.getValue().getOperator());
        verify(instanceService).syncTasks(any(Instance.class), any());
        verify(instanceService).syncCcs(any(Instance.class), any());
        verify(instanceService, never()).finish(any(), any(), any());
    }

    @Test
    void shouldOnlyRunEventRelevantBranches() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        when(gateway.isAlive("p1")).thenReturn(true);

        RuntimeSyncExecutor.SyncHint hint = RuntimeSyncExecutor.SyncHint.fromEventTypes(List.of("TASK_CREATED"));
        executor(instanceService, taskService, gateway).sync(instance(1L, "p1"), hint);

        // 事件链路不再每轮做组织对齐 / 超时扫描 / 抄送历史查询
        verify(instanceService, never()).reconcileTasks(any(Instance.class), any());
        verify(taskService, never()).process(any());
        verify(instanceService, never()).syncCcs(any(Instance.class), any());
        verify(instanceService).syncTasks(any(Instance.class), any());
    }

    @Test
    void shouldFinishApprovedWhenEngineEnded() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        when(gateway.isAlive("p1")).thenReturn(false);
        when(gateway.isAutoRefused("p1")).thenReturn(false);

        boolean finished = executor(instanceService, taskService, gateway)
                .sync(instance(1L, "p1"));

        assertTrue(finished);
        verify(instanceService).finish(1L, Instance.Status.APPROVED, WebOperator.SYS);
        verify(instanceService, never()).syncTasks(any(Instance.class), any());
        verify(instanceService, never()).reconcileTasks(any(Instance.class), any());
        verify(instanceService).syncCcs(any(Instance.class), any());
    }

    @Test
    void shouldFinishRejectedWhenAutoRefused() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        when(gateway.isAlive("p1")).thenReturn(false);
        when(gateway.isAutoRefused("p1")).thenReturn(true);

        executor(instanceService, taskService, gateway).sync(instance(1L, "p1"));

        verify(instanceService).finish(1L, Instance.Status.REJECTED, WebOperator.SYS);
    }

    @Test
    void shouldSkipWhenProcessInstanceIdMissing() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);

        boolean finished = executor(instanceService, taskService, gateway)
                .sync(instance(1L, " "));

        assertFalse(finished);
        verifyNoInteractions(gateway, instanceService, taskService);
    }

    @Test
    void shouldSkipWhenAnotherNodeHoldsLock() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceTaskService taskService = mock(InstanceTaskService.class);
        ProcessRuntimeGateway gateway = mock(ProcessRuntimeGateway.class);
        DistributedLock lock = mock(DistributedLock.class);

        boolean finished = new RuntimeSyncExecutor(instanceService, taskService, gateway,
                lock, new FlowRuntimeMetrics()).sync(instance(1L, "p1"));

        assertFalse(finished);
        verifyNoInteractions(gateway, instanceService, taskService);
    }

    private static RuntimeSyncExecutor executor(InstanceService instanceService,
                                                InstanceTaskService taskService,
                                                ProcessRuntimeGateway gateway) {
        DistributedLock lock = mock(DistributedLock.class);
        when(lock.tryExecute(anyString(), any(), any(LockOptions.class), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(3)).run();
                    return true;
                });
        return new RuntimeSyncExecutor(instanceService, taskService, gateway,
                lock, new FlowRuntimeMetrics());
    }

    private static Instance instance(Long id, String processInstanceId) {
        Instance instance = new Instance();
        instance.setId(id);
        instance.setFlowableProcessInstanceId(processInstanceId);
        return instance;
    }
}
