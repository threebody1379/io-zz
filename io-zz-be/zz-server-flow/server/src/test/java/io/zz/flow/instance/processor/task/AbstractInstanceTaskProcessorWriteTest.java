package io.zz.flow.instance.processor.task;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import io.zz.mdm.person.PersonApi;
import io.zz.flow.instance.runtime.PersonResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务表基本写入口的路由契约：insertTask / updateTask / markDone / applyTransfer 全部走
 * {@link InstanceTaskService#upsert}，不再直连 Mapper，保证每次变更都能发事件。
 */
class AbstractInstanceTaskProcessorWriteTest {

    private final InstanceTaskService instanceTaskService = mock(InstanceTaskService.class);
    private final InstanceTaskMapper instanceTaskMapper = mock(InstanceTaskMapper.class);
    private final WebOperator operator = WebOperator.builder()
            .operatorId(9L).operatorName("审批人").build();

    private TestProcessor processor;

    @BeforeEach
    void setUp() {
        when(instanceTaskService.upsert(any(InstanceTaskService.UpsertReq.class)))
                .thenReturn(InstanceTaskService.UpsertDTO.builder().changed(true).build());
        processor = new TestProcessor(instanceTaskService, instanceTaskMapper);
    }

    @Test
    void shouldRouteInsertThroughUpsert() {
        InstanceTask record = InstanceTask.builder()
                .instanceId(7L).status(InstanceTask.Status.PENDING).build();

        assertSame(record, processor.insert(record, operator));

        ArgumentCaptor<InstanceTaskService.UpsertReq> req =
                ArgumentCaptor.forClass(InstanceTaskService.UpsertReq.class);
        verify(instanceTaskService).upsert(req.capture());
        assertSame(record, req.getValue().getTask());
        assertSame(operator, req.getValue().getOperator());
        assertNull(req.getValue().getPatch());
        verify(instanceTaskMapper, never()).insert(any(InstanceTask.class));
    }

    @Test
    void shouldRouteUpdateThroughUpsertWithPatch() {
        assertTrue(processor.update(42L, operator, w -> w.set(InstanceTask::getStatus, InstanceTask.Status.DONE)));

        ArgumentCaptor<InstanceTaskService.UpsertReq> req =
                ArgumentCaptor.forClass(InstanceTaskService.UpsertReq.class);
        verify(instanceTaskService).upsert(req.capture());
        assertEquals(Long.valueOf(42L), req.getValue().getTask().getId());
        assertSame(operator, req.getValue().getOperator());
        assertNotNull(req.getValue().getPatch());
        verify(instanceTaskMapper, never()).update(any(), any());
    }

    @Test
    void shouldRouteMarkDoneAndTransferThroughUpsert() {
        InstanceTask task = InstanceTask.builder().id(42L).assigneePersonId(9L).assigneePersonName("审批人").build();

        processor.done(task, InstanceTask.Action.APPROVED, "同意", operator);
        processor.transfer(task, 10L, "张三", "外出", operator);

        verify(instanceTaskService, times(2)).upsert(any(InstanceTaskService.UpsertReq.class));
        verify(instanceTaskMapper, never()).update(any(), any());
    }

    private static class TestProcessor extends AbstractInstanceTaskProcessor {

        TestProcessor(InstanceTaskService instanceTaskService, InstanceTaskMapper instanceTaskMapper) {
            super(instanceTaskService, mock(InstanceService.class), instanceTaskMapper,
                    mock(ProcessRuntimeGateway.class), mock(InstanceTaskSynchronizer.class), mock(PersonResolver.class));
        }

        @Override
        public InstanceTaskProcessor.ProcessResult process(InstanceTaskProcessor.ProcessContext context) {
            return null;
        }

        InstanceTask insert(InstanceTask record, WebOperator operator) {
            return insertTask(record, operator);
        }

        boolean update(Long id, WebOperator operator, Consumer<LambdaUpdateWrapper<InstanceTask>> patch) {
            return updateTask(id, operator, patch);
        }

        void done(InstanceTask task, InstanceTask.Action action, String comment, WebOperator operator) {
            markDone(task, action, comment, operator);
        }

        void transfer(InstanceTask task, Long targetPersonId, String targetName,
                      String comment, WebOperator operator) {
            applyTransfer(task, targetPersonId, targetName, comment, operator);
        }
    }
}
