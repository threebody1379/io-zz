package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.InstanceTaskUpsertedPayload;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * 标准 upsert：新增补操作人四件套、局部更新只落传入字段、CAS 条件命中才写库，
 * 且「只在实际变更时发事件」。
 */
class InstanceTaskServiceImplUpsertTest {

    private InstanceTaskServiceImpl service;
    private EventProducer eventProducer;
    private InstanceTaskService.InstanceTaskDTO exist;

    @BeforeAll
    static void initTableInfo() {
        // nonNullContent 依赖 MyBatis-Plus 的 TableInfo 元数据，单测里先注册实体
        if (TableInfoHelper.getTableInfo(InstanceTask.class) == null) {
            TableInfoHelper.initTableInfo(
                    new MapperBuilderAssistant(new MybatisConfiguration(), ""), InstanceTask.class);
        }
    }

    @BeforeEach
    void setUp() {
        eventProducer = mock(EventProducer.class);
        service = spy(new InstanceTaskServiceImpl(
                eventProducer,
                mock(InstanceBeanConverter.class),
                mock(InstanceService.class),
                mock(ProcessRuntimeGateway.class),
                mock(ApplicationContext.class)));
        exist = new InstanceTaskService.InstanceTaskDTO();
        exist.setId(42L);
        exist.setStatus(InstanceTask.Status.PENDING);
        doReturn(List.of(exist)).when(service).list(any(InstanceTaskService.ListReq.class));
        doReturn(true).when(service).updateById(any(InstanceTask.class));
        doReturn(true).when(service).update(any());
    }

    private static WebOperator operator() {
        return WebOperator.builder().operatorId(9L).operatorName("审批人").build();
    }

    private static InstanceTask newTask() {
        return InstanceTask.builder()
                .instanceId(7L)
                .nodeId("n1")
                .nodeName("部门经理审批")
                .flowableTaskId("t1")
                .status(InstanceTask.Status.PENDING)
                .build();
    }

    private ArgumentCaptor<InstanceTaskUpsertedPayload> sentPayload() {
        ArgumentCaptor<InstanceTaskUpsertedPayload> payload =
                ArgumentCaptor.forClass(InstanceTaskUpsertedPayload.class);
        verify(eventProducer).send(eq(FlowEventCode.INSTANCE_TASK_UPSERTED), payload.capture());
        return payload;
    }

    @Test
    void shouldFillOperatorFieldsAndSendEventOnCreate() {
        InstanceTaskService.InstanceTaskDTO created = new InstanceTaskService.InstanceTaskDTO();
        created.setId(99L);
        doReturn(List.of(created)).when(service).list(any(InstanceTaskService.ListReq.class));
        doAnswer(invocation -> {
            InstanceTask saved = invocation.getArgument(0);
            saved.setId(99L);
            return true;
        }).when(service).save(any(InstanceTask.class));

        InstanceTaskService.UpsertDTO result = service.upsert(InstanceTaskService.UpsertReq.builder()
                .task(newTask()).operator(operator()).build());

        ArgumentCaptor<InstanceTask> captor = ArgumentCaptor.forClass(InstanceTask.class);
        verify(service).save(captor.capture());
        InstanceTask saved = captor.getValue();
        assertEquals("审批人", saved.getCreator());
        assertEquals(Long.valueOf(9L), saved.getCreatorId());
        assertEquals("审批人", saved.getModifier());
        assertEquals(Long.valueOf(9L), saved.getModifierId());
        assertTrue(result.isChanged());
        assertSame(created, result.getTask());
        InstanceTaskUpsertedPayload payload = sentPayload().getValue();
        assertNull(payload.getOldValue());
        assertSame(created, payload.getNewValue());
        verify(service, never()).updateById(any(InstanceTask.class));
    }

    @Test
    void shouldOnlyWriteNonNullFieldsAndSendEventOnPartialUpdate() {
        InstanceTask patch = InstanceTask.builder()
                .id(42L)
                .status(InstanceTask.Status.DONE)
                .comment("同意")
                .build();

        InstanceTaskService.UpsertDTO result = service.upsert(InstanceTaskService.UpsertReq.builder()
                .task(patch).operator(operator()).build());

        ArgumentCaptor<InstanceTask> captor = ArgumentCaptor.forClass(InstanceTask.class);
        verify(service).updateById(captor.capture());
        InstanceTask updated = captor.getValue();
        assertEquals(Long.valueOf(42L), updated.getId());
        assertEquals(InstanceTask.Status.DONE, updated.getStatus());
        assertEquals("同意", updated.getComment());
        assertNull(updated.getAction());
        assertNull(updated.getCreator());
        assertEquals("审批人", updated.getModifier());
        assertEquals(Long.valueOf(9L), updated.getModifierId());
        assertTrue(result.isChanged());
        assertSame(exist, sentPayload().getValue().getOldValue());
        verify(service, never()).save(any(InstanceTask.class));
    }

    @Test
    void shouldSkipWriteAndEventWhenOnlyIdProvided() {
        InstanceTaskService.UpsertDTO result = service.upsert(InstanceTaskService.UpsertReq.builder()
                .task(InstanceTask.builder().id(42L).build())
                .operator(operator())
                .build());

        assertFalse(result.isChanged());
        assertSame(exist, result.getTask());
        verify(service, never()).updateById(any(InstanceTask.class));
        verify(eventProducer, never()).send(any(), any());
    }

    @Test
    void shouldUsePatchForCasAndSendEventWhenHit() {
        AtomicBoolean patchApplied = new AtomicBoolean(false);

        InstanceTaskService.UpsertDTO result = service.upsert(InstanceTaskService.UpsertReq.builder()
                .task(InstanceTask.builder().id(42L).build())
                .operator(operator())
                .patch(w -> {
                    patchApplied.set(true);
                    w.eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                            .set(InstanceTask::getStatus, InstanceTask.Status.CANCELLED);
                })
                .build());

        assertTrue(patchApplied.get());
        verify(service).update(any());
        assertTrue(result.isChanged());
        assertSame(exist, sentPayload().getValue().getOldValue());
        verify(service, never()).updateById(any(InstanceTask.class));
    }

    @Test
    void shouldNotSendEventWhenCasMissed() {
        doReturn(false).when(service).update(any());

        InstanceTaskService.UpsertDTO result = service.upsert(InstanceTaskService.UpsertReq.builder()
                .task(InstanceTask.builder().id(42L).build())
                .operator(operator())
                .patch(w -> w.eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                        .set(InstanceTask::getStatus, InstanceTask.Status.CANCELLED))
                .build());

        assertFalse(result.isChanged());
        assertSame(exist, result.getTask());
        verify(eventProducer, never()).send(any(), any());
    }
}
