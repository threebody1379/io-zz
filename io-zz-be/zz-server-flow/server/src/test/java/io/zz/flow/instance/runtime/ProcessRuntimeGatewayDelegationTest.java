package io.zz.flow.instance.runtime;

import org.flowable.engine.TaskService;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 委托（代办）网关单测：引擎侧的 owner / assignee / delegationState 语义。
 * <p>
 * Flowable 不允许直接办结处于委托中的任务（需先 resolve），因此委托链路的调用顺序是断言重点。
 */
class ProcessRuntimeGatewayDelegationTest {

    @Test
    void shouldResolveDelegationBeforeCompleting() {
        TaskService taskService = mock(TaskService.class);
        Task task = mock(Task.class);
        when(task.getDelegationState()).thenReturn(DelegationState.PENDING);
        when(task.getAssignee()).thenReturn("8");
        stubTask(taskService, task);

        gateway(taskService).completeTask("t1", 7L);

        // 先解除委托（assignee 回到委托人），再签给实际办理人，最后办结
        InOrder order = inOrder(taskService);
        order.verify(taskService).resolveTask("t1");
        order.verify(taskService).setAssignee("t1", "7");
        order.verify(taskService).complete("t1");
        verify(taskService, never()).claim(anyString(), anyString());
    }

    @Test
    void shouldClaimPublicTaskThenComplete() {
        TaskService taskService = mock(TaskService.class);
        Task task = mock(Task.class);
        when(task.getDelegationState()).thenReturn(null);
        when(task.getAssignee()).thenReturn(null);
        stubTask(taskService, task);

        gateway(taskService).completeTask("t1", 7L);

        InOrder order = inOrder(taskService);
        order.verify(taskService).claim("t1", "7");
        order.verify(taskService).complete("t1");
        verify(taskService, never()).resolveTask(anyString());
    }

    @Test
    void shouldKeepOriginalOwnerWhenDelegating() {
        TaskService taskService = mock(TaskService.class);
        Task task = mock(Task.class);
        // 已被委托过：链式委托需保留最初的委托人
        when(task.getOwner()).thenReturn("5");
        stubTask(taskService, task);

        assertTrue(gateway(taskService).delegateTask("t1", 7L, 8L));

        InOrder order = inOrder(taskService);
        order.verify(taskService).setOwner("t1", "5");
        order.verify(taskService).delegateTask("t1", "8");
    }

    @Test
    void shouldWriteOwnerWhenDelegatingUnownedTask() {
        TaskService taskService = mock(TaskService.class);
        Task task = mock(Task.class);
        when(task.getOwner()).thenReturn(null);
        stubTask(taskService, task);

        assertTrue(gateway(taskService).delegateTask("t1", 7L, 8L));

        verify(taskService).setOwner("t1", "7");
        verify(taskService).delegateTask("t1", "8");
    }

    @Test
    void shouldReturnTaskToOwnerWhenResolvingDelegation() {
        TaskService taskService = mock(TaskService.class);
        Task task = mock(Task.class);
        when(task.getDelegationState()).thenReturn(DelegationState.PENDING);
        when(task.getOwner()).thenReturn("7");
        stubTask(taskService, task);

        assertTrue(gateway(taskService).resolveDelegation("t1", 7L));

        verify(taskService).resolveTask("t1");
        // 引擎 owner 已在时无需兜底回填受理人
        verify(taskService, never()).setAssignee(anyString(), anyString());
    }

    @Test
    void shouldIgnoreResolveWhenTaskIsNotDelegated() {
        TaskService taskService = mock(TaskService.class);
        Task task = mock(Task.class);
        when(task.getDelegationState()).thenReturn(DelegationState.RESOLVED);
        stubTask(taskService, task);

        assertFalse(gateway(taskService).resolveDelegation("t1", 7L));

        verify(taskService, never()).resolveTask(anyString());
    }

    private static ProcessRuntimeGateway gateway(TaskService taskService) {
        return new ProcessRuntimeGateway(null, taskService, null, null, null);
    }

    private static void stubTask(TaskService taskService, Task task) {
        TaskQuery query = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(query);
        when(query.taskId(anyString())).thenReturn(query);
        when(query.singleResult()).thenReturn(task);
    }
}
