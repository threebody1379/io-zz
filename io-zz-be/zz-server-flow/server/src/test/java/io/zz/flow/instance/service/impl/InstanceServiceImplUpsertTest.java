package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.InstanceUpsertedPayload;
import io.zz.flow.instance.runtime.InstanceCcSynchronizer;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.PersonResolver;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 标准 upsert：局部更新只落传入字段 + 修改人，只有 id 时不生成非法 SQL，新增补操作人四件套。
 */
class InstanceServiceImplUpsertTest {

    private InstanceServiceImpl service;
    private EventProducer eventProducer;
    private InstanceBeanConverter beanConverter;
    private InstanceService.InstanceDTO exist;

    @BeforeAll
    static void initTableInfo() {
        // nonNullContent 依赖 MyBatis-Plus 的 TableInfo 元数据，单测里先注册实体
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Instance.class);
    }

    @BeforeEach
    void setUp() {
        eventProducer = mock(EventProducer.class);
        beanConverter = mock(InstanceBeanConverter.class);
        PersonResolver personResolver = mock(PersonResolver.class);
        when(personResolver.requirePersonId(any(WebOperator.class), anyString())).thenReturn(9L);
        service = spy(new InstanceServiceImpl(
                eventProducer,
                beanConverter,
                mock(InstanceTaskMapper.class),
                mock(ProcessRuntimeGateway.class),
                mock(InstanceTaskSynchronizer.class),
                mock(InstanceCcSynchronizer.class),
                personResolver,
                mock(ApplicationContext.class)));
        exist = new InstanceService.InstanceDTO();
        exist.setId(42L);
        exist.setTitle("原标题");
        exist.setStatus(Instance.Status.RUNNING);
        // upsert / finish 统一走 getById 口径读取；fromInstance 透传返回入参，便于断言 same
        doReturn(exist).when(service).getById(any());
        doAnswer(invocation -> invocation.getArgument(0)).when(beanConverter).fromInstance(any());
        doReturn(true).when(service).updateById(any(Instance.class));
    }

    private static WebOperator operator() {
        return WebOperator.builder()
                .operatorId(9L)
                .operatorName("审批人")
                .operatorOrgId(3L)
                .operatorOrgName("研发部")
                .build();
    }

    @Test
    void shouldOnlyWriteFormDataAndModifierOnPartialUpdate() {
        Map<String, Object> formData = Map.of("amount", 100, "reason", "补填");
        Instance patch = Instance.builder().id(42L).formData(formData).build();

        InstanceService.UpsertDTO result = service.upsert(InstanceService.UpsertReq.builder()
                .instance(patch).operator(operator()).build());

        ArgumentCaptor<Instance> captor = ArgumentCaptor.forClass(Instance.class);
        verify(service).updateById(captor.capture());
        Instance updated = captor.getValue();
        assertEquals(Long.valueOf(42L), updated.getId());
        assertEquals(formData, updated.getFormData());
        // 局部更新：模板快照 / 状态 / 创建人字段都不参与写入，避免覆盖库中其它列
        assertNull(updated.getTitle());
        assertNull(updated.getStatus());
        assertNull(updated.getCreator());
        assertEquals("审批人", updated.getModifier());
        assertEquals(Long.valueOf(9L), updated.getModifierId());
        assertSame(exist, result.getInstance());
        verify(service, never()).save(any(Instance.class));
        // 实际写入后发事件：携带变更前后快照
        ArgumentCaptor<InstanceUpsertedPayload> payload = ArgumentCaptor.forClass(InstanceUpsertedPayload.class);
        verify(eventProducer).send(eq(FlowEventCode.INSTANCE_UPSERTED), payload.capture());
        assertSame(exist, payload.getValue().getOldValue());
        assertSame(exist, payload.getValue().getNewValue());
    }

    @Test
    void shouldSkipUpdateWhenOnlyIdProvided() {
        InstanceService.UpsertDTO result = service.upsert(InstanceService.UpsertReq.builder()
                .instance(Instance.builder().id(42L).build())
                .operator(operator())
                .build());

        verify(service, never()).updateById(any(Instance.class));
        assertSame(exist, result.getInstance());
        // 只有 id 没有可写字段：不写库也不发事件
        verify(eventProducer, never()).send(any(), any());
    }

    @Test
    void shouldRejectUnknownInstance() {
        doReturn(null).when(service).getById(any());
        InstanceService.UpsertReq req = InstanceService.UpsertReq.builder()
                .instance(Instance.builder().id(42L).formData(Map.of("a", 1)).build())
                .operator(operator())
                .build();

        assertThrows(RuntimeException.class, () -> service.upsert(req));
        verify(service, never()).updateById(any(Instance.class));
        verify(service, never()).save(any(Instance.class));
    }

    @Test
    void shouldFillOperatorFieldsOnCreate() {
        InstanceService.InstanceDTO created = new InstanceService.InstanceDTO();
        created.setId(99L);
        doReturn(created).when(service).getById(any());
        doAnswer(invocation -> {
            Instance saved = invocation.getArgument(0);
            saved.setId(99L);
            return true;
        }).when(service).save(any(Instance.class));

        InstanceService.UpsertDTO result = service.upsert(InstanceService.UpsertReq.builder()
                .instance(Instance.builder()
                        .code("code-1")
                        .title("申请标题")
                        .templateId(5L)
                        .status(Instance.Status.RUNNING)
                        .build())
                .operator(operator())
                .build());

        ArgumentCaptor<Instance> captor = ArgumentCaptor.forClass(Instance.class);
        verify(service).save(captor.capture());
        Instance saved = captor.getValue();
        assertEquals("审批人", saved.getCreator());
        assertEquals(Long.valueOf(9L), saved.getCreatorId());
        assertEquals("审批人", saved.getModifier());
        assertEquals(Long.valueOf(9L), saved.getModifierId());
        assertEquals(Long.valueOf(3L), saved.getOrgId());
        assertEquals("研发部", saved.getOrgName());
        assertEquals(Long.valueOf(9L), saved.getApplicantPersonId());
        assertEquals("审批人", saved.getApplicantPersonName());
        assertNotNull(saved.getStartTime());
        assertSame(created, result.getInstance());
        verify(service, never()).updateById(any(Instance.class));
        // 新增事件：oldValue 为空
        ArgumentCaptor<InstanceUpsertedPayload> payload = ArgumentCaptor.forClass(InstanceUpsertedPayload.class);
        verify(eventProducer).send(eq(FlowEventCode.INSTANCE_UPSERTED), payload.capture());
        assertNull(payload.getValue().getOldValue());
        assertSame(created, payload.getValue().getNewValue());
    }

    @Test
    void shouldRejectCreateWithoutRequiredSnapshot() {
        InstanceService.UpsertReq req = InstanceService.UpsertReq.builder()
                .instance(Instance.builder().formData(Map.of("a", 1)).build())
                .operator(operator())
                .build();

        assertThrows(RuntimeException.class, () -> service.upsert(req));
        verify(service, never()).save(any(Instance.class));
    }
}
