package io.zz.wms.core.event.inner.handler;

import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.wms.core.dao.LogMapper;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** 事件消费侧日志契约：LogSummaryUtils 生成摘要、敏感字段掩码后直接写 wms_log。 */
class CoreEventHandlerTest {

    @Test
    void shouldWriteUpdateLogWithFieldSummary() {
        LogMapper logMapper = mock(LogMapper.class);
        CoreEventHandler handler = new CoreEventHandler(mock(EventConsumer.class), logMapper);
        handler.register();

        Map<String, Object> oldValue = Map.of("id", 1, "code", "WH001", "name", "老仓库", "version", 0);
        Map<String, Object> newValue = Map.of("id", 1, "code", "WH001", "name", "新仓库", "version", 1);
        handler.onEvent(event(1L, oldValue, newValue), null);

        Log log = captured(logMapper);
        assertEquals(Log.RefType.WAREHOUSE, log.getRefType());
        assertEquals(1L, log.getRefId());
        assertEquals("UPDATE", log.getAction());
        assertTrue(log.getSummary().contains("【仓库名称】"));
        assertTrue(log.getSummary().contains("新仓库"));
    }

    @Test
    void shouldWriteCreateLogWithInsertSummaryAndMaskPhone() {
        LogMapper logMapper = mock(LogMapper.class);
        CoreEventHandler handler = new CoreEventHandler(mock(EventConsumer.class), logMapper);
        handler.register();

        Map<String, Object> newValue = Map.of(
                "id", 2, "name", "华东中心仓", "contactPhone", "13800138000");
        handler.onEvent(event(2L, null, newValue), null);

        Log log = captured(logMapper);
        assertEquals("CREATE", log.getAction());
        assertNull(log.getOldValue());
        assertTrue(log.getSummary().contains("【新增仓库】"));
        assertFalse(log.getNewValue().contains("13800138000"));
        assertTrue(log.getNewValue().contains("contactPhone"));
    }

    private Log captured(LogMapper logMapper) {
        ArgumentCaptor<Log> captor = ArgumentCaptor.forClass(Log.class);
        verify(logMapper).insert(captor.capture());
        return captor.getValue();
    }

    private Event event(Long refId, Object oldValue, Object newValue) {
        return Event.builder()
                .eventCode(CoreEventCode.WAREHOUSE_UPSERTED.getEventName())
                .data(CoreUpsertedPayload.builder()
                        .refType(Log.RefType.WAREHOUSE.name())
                        .refId(refId)
                        .oldValue(oldValue)
                        .newValue(newValue)
                        .operator(WebOperator.SYS)
                        .build())
                .build();
    }
}
