package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.support.common.web.WebOperator;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 「审批人为空」策略单测：按节点 approvalPolicy.noUserHandler 决定自动通过 / 驳回 / 转交 / 公共待办。
 */
class InstanceTaskSynchronizerTest {

    @BeforeAll
    static void initTableInfo() {
        // lambda 条件需要实体元数据（列名映射）缓存，脱离 Spring 容器时手动初始化
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, "test"), InstanceTask.class);
    }

    @Test
    void shouldAutoApproveWhenNoUserHandlerIsNext() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(pending("t1")));
        RecordingGateway gateway = new RecordingGateway(policy(ProcessRuntimeGateway.TaskPolicy.TO_NEXT, null));

        InstanceTaskSynchronizer.NoUserOutcome outcome =
                new InstanceTaskSynchronizer(gateway, mapper).applyNoUserPolicy(instance(), WebOperator.SYS);

        assertEquals(InstanceTaskSynchronizer.NoUserOutcome.PROGRESSED, outcome);
        assertEquals(List.of("t1"), gateway.completed);
        // 自动通过需留痕（待办置为已办理）
        verify(mapper).update(any(), any());
    }

    @Test
    void shouldKeepPublicTodoWhenNoUserHandlerIsAdmin() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(pending("t1")));
        RecordingGateway gateway = new RecordingGateway(policy(ProcessRuntimeGateway.TaskPolicy.TO_ADMIN, null));

        InstanceTaskSynchronizer.NoUserOutcome outcome =
                new InstanceTaskSynchronizer(gateway, mapper).applyNoUserPolicy(instance(), WebOperator.SYS);

        // 公共待办：不办结、不改派、不改记录，任一登录用户可签收
        assertEquals(InstanceTaskSynchronizer.NoUserOutcome.NONE, outcome);
        assertTrue(gateway.completed.isEmpty());
        assertTrue(gateway.assigned.isEmpty());
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void shouldRefuseWhenNoUserHandlerIsRefuse() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(pending("t1")));
        RecordingGateway gateway = new RecordingGateway(policy(ProcessRuntimeGateway.TaskPolicy.TO_REFUSE, null));

        InstanceTaskSynchronizer.NoUserOutcome outcome =
                new InstanceTaskSynchronizer(gateway, mapper).applyNoUserPolicy(instance(), WebOperator.SYS);

        // 引擎实例由同步器终止，实例终态由调用方回填
        assertEquals(InstanceTaskSynchronizer.NoUserOutcome.REFUSED, outcome);
        assertEquals(List.of("pid-1"), gateway.deleted);
        verify(mapper).update(any(), any());
    }

    @Test
    void shouldAssignConfiguredUserWhenNoUserHandlerIsUser() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(pending("t1")));
        RecordingGateway gateway = new RecordingGateway(policy(ProcessRuntimeGateway.TaskPolicy.TO_USER, "7"));

        InstanceTaskSynchronizer.NoUserOutcome outcome =
                new InstanceTaskSynchronizer(gateway, mapper).applyNoUserPolicy(instance(), WebOperator.SYS);

        // 转交不推进流程，故不需要再同步下一轮
        assertEquals(InstanceTaskSynchronizer.NoUserOutcome.NONE, outcome);
        assertEquals(List.of(7L), gateway.assigned);
        verify(mapper).update(any(), any());
    }

    @Test
    void shouldNotTouchTaskWhenAssignTargetMissing() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(pending("t1")));
        RecordingGateway gateway = new RecordingGateway(policy(ProcessRuntimeGateway.TaskPolicy.TO_USER, "7"));
        gateway.assignSucceeds = false;

        InstanceTaskSynchronizer.NoUserOutcome outcome =
                new InstanceTaskSynchronizer(gateway, mapper).applyNoUserPolicy(instance(), WebOperator.SYS);

        // 引擎任务已消失：不回填受理人，避免指向已不存在任务的待办
        assertEquals(InstanceTaskSynchronizer.NoUserOutcome.NONE, outcome);
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void shouldRealignPendingAssigneesWhenCandidatesChange() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t1");
        when(task.getAssignee()).thenReturn(null);

        InstanceTask kept = record(11L, "t1", 7L, InstanceTask.Status.PENDING);
        InstanceTask removed = record(12L, "t1", 8L, InstanceTask.Status.PENDING);
        InstanceTask approved = record(13L, "t1", 6L, InstanceTask.Status.DONE);
        when(mapper.selectList(any())).thenReturn(List.of(kept, removed, approved));

        RecordingGateway gateway = new RecordingGateway(ProcessRuntimeGateway.TaskPolicy.empty());
        gateway.tasks = List.of(task);
        // 8 已不在候选人中（取消），9 新增（补建），6 已办结（保持）
        gateway.candidateUserIds = List.of("7", "9");

        int changed = new InstanceTaskSynchronizer(gateway, mapper)
                .reconcilePendingAssignees(instance(), WebOperator.SYS);

        assertEquals(2, changed);
        verify(mapper, times(1)).insert(any(InstanceTask.class));
        verify(mapper, times(1)).update(any(), any());
    }

    @Test
    void shouldKeepAddedSignRecordWhenRealigning() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t1");
        when(task.getAssignee()).thenReturn("7");

        InstanceTask origin = record(11L, "t1", 7L, InstanceTask.Status.PENDING);
        // 加签人是业务层追加的必审人，不在引擎候选人中，对齐时不能被取消
        InstanceTask added = record(12L, "t1", 8L, InstanceTask.Status.PENDING);
        added.setSignType(InstanceTask.SignType.PARALLEL);
        when(mapper.selectList(any())).thenReturn(List.of(origin, added));

        RecordingGateway gateway = new RecordingGateway(ProcessRuntimeGateway.TaskPolicy.empty());
        gateway.tasks = List.of(task);

        int changed = new InstanceTaskSynchronizer(gateway, mapper)
                .reconcilePendingAssignees(instance(), WebOperator.SYS);

        assertEquals(0, changed);
        verify(mapper, never()).update(any(), any());
        verify(mapper, never()).insert(any(InstanceTask.class));
    }

    @Test
    void shouldDoNothingWithoutPendingTask() {
        InstanceTaskMapper mapper = mock(InstanceTaskMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        RecordingGateway gateway = new RecordingGateway(policy(ProcessRuntimeGateway.TaskPolicy.TO_NEXT, null));

        InstanceTaskSynchronizer.NoUserOutcome outcome =
                new InstanceTaskSynchronizer(gateway, mapper).applyNoUserPolicy(instance(), WebOperator.SYS);

        assertEquals(InstanceTaskSynchronizer.NoUserOutcome.NONE, outcome);
        assertTrue(gateway.completed.isEmpty());
        verify(mapper, never()).update(any(), any());
    }

    private static Instance instance() {
        return Instance.builder()
                .id(9L)
                .flowableDefId("p_demo:1:1")
                .flowableProcessInstanceId("pid-1")
                .build();
    }

    private static InstanceTask pending(String flowableTaskId) {
        return InstanceTask.builder()
                .id(1L)
                .instanceId(9L)
                .nodeId("n1")
                .nodeName("部门经理审批")
                .flowableTaskId(flowableTaskId)
                .status(InstanceTask.Status.PENDING)
                .build();
    }

    private static InstanceTask record(Long id, String flowableTaskId, Long assigneeId, InstanceTask.Status status) {
        return InstanceTask.builder()
                .id(id)
                .instanceId(9L)
                .nodeId("n1")
                .nodeName("会签审批")
                .flowableTaskId(flowableTaskId)
                .assigneeId(assigneeId)
                .status(status)
                .build();
    }

    private static ProcessRuntimeGateway.TaskPolicy policy(String noUserType, String assigned) {
        ProcessRuntimeGateway.TaskPolicy policy = new ProcessRuntimeGateway.TaskPolicy();
        ProcessRuntimeGateway.TaskPolicy.NoUserHandler handler = new ProcessRuntimeGateway.TaskPolicy.NoUserHandler();
        handler.setType(noUserType);
        handler.setAssigned(assigned);
        policy.setNoUserHandler(handler);
        return policy;
    }

    /** 用匿名子类记录网关调用，避免依赖真实 Flowable 引擎 */
    private static final class RecordingGateway extends ProcessRuntimeGateway {

        private final TaskPolicy policy;
        private final List<String> completed = new ArrayList<>();
        private final List<String> deleted = new ArrayList<>();
        private final List<Long> assigned = new ArrayList<>();
        /** 模拟引擎任务已不存在（转派失败） */
        private boolean assignSucceeds = true;
        /** 当前活跃任务与候选人（用于对齐用例） */
        private List<Task> tasks = List.of();
        private List<String> candidateUserIds = List.of();

        @Override
        public List<Task> activeTasks(String processInstanceId) {
            return tasks;
        }

        @Override
        public List<String> candidateUserIds(String flowableTaskId) {
            return candidateUserIds;
        }

        RecordingGateway(TaskPolicy policy) {
            super(null, null, null, null, null);
            this.policy = policy;
        }

        @Override
        public TaskPolicy taskPolicy(String processDefinitionId, String activityId) {
            return policy;
        }

        @Override
        public void completeTask(String flowableTaskId, Long operatorId) {
            completed.add(flowableTaskId);
        }

        @Override
        public void deleteProcessInstance(String processInstanceId, String reason) {
            deleted.add(processInstanceId);
        }

        @Override
        public boolean assignTask(String flowableTaskId, Long userId) {
            assigned.add(userId);
            return assignSucceeds;
        }
    }
}
