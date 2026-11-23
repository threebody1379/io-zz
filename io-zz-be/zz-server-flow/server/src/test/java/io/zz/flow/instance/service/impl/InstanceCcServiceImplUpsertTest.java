package io.zz.flow.instance.service.impl;

import io.zz.flow.instance.dao.InstanceCcMapper;
import io.zz.flow.instance.entity.InstanceCc;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceCcService;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.Serializable;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 抄送统一写入：真正写库才发事件，已存在 / 并发唯一键冲突不发。 */
class InstanceCcServiceImplUpsertTest {

    @Test
    void shouldEmitEventOnlyWhenInserted() {
        Fixture f = fixture();
        when(f.mapper.selectList(any())).thenReturn(List.of());

        InstanceCcService.UpsertDTO result = f.service.upsert(req());

        assertTrue(result.isChanged());
        verify(f.eventProducer).send(eq(FlowEventCode.INSTANCE_CC_UPSERTED), any(Serializable.class));
    }

    @Test
    void shouldSkipExistingRecordWithoutEvent() {
        Fixture f = fixture();
        when(f.mapper.selectList(any())).thenReturn(List.of(
                InstanceCc.builder().instanceId(9L).nodeId("n_cc1").ccPersonId(2001L).build()));

        InstanceCcService.UpsertDTO result = f.service.upsert(req());

        assertFalse(result.isChanged());
        verify(f.eventProducer, never()).send(eq(FlowEventCode.INSTANCE_CC_UPSERTED), any(Serializable.class));
    }

    private static InstanceCcService.UpsertReq req() {
        return InstanceCcService.UpsertReq.builder()
                .cc(InstanceCc.builder()
                        .instanceId(9L)
                        .nodeId("n_cc1")
                        .nodeName("抄送财务")
                        .ccPersonId(2001L)
                        .build())
                .operator(WebOperator.SYS)
                .build();
    }

    private static Fixture fixture() {
        InstanceCcMapper mapper = mock(InstanceCcMapper.class);
        EventProducer eventProducer = mock(EventProducer.class);
        InstanceCcServiceImpl service = spy(new InstanceCcServiceImpl(
                mock(InstanceBeanConverter.class), mock(InstanceService.class), eventProducer));
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        doReturn(true).when(service).save(any(InstanceCc.class));
        return new Fixture(mapper, eventProducer, service);
    }

    private record Fixture(InstanceCcMapper mapper, EventProducer eventProducer, InstanceCcServiceImpl service) {
    }
}
