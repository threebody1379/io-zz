package io.zz.wms.core.service.impl;

import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.StockRecordService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.Serializable;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 库存流水 upsert 契约：仅新增；更新尝试抛不支持异常；新增后发事件。 */
class StockRecordServiceTest {

    @Test
    void shouldRejectUpdate() {
        StockRecordServiceImpl service = new StockRecordServiceImpl(
                mock(BeanConverter.class), mock(EventProducer.class));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.upsert(
                StockRecordService.UpsertReq.builder()
                        .stockRecord(StockRecord.builder().id(1L).code("SR001").build())
                        .operator(WebOperator.SYS)
                        .build()));

        assertTrue(ex.getMessage().contains("不支持更新"));
    }

    @Test
    void shouldSendEventOnInsert() {
        BeanConverter beanConverter = mock(BeanConverter.class);
        EventProducer eventProducer = mock(EventProducer.class);
        StockRecordServiceImpl service = new StockRecordServiceImpl(beanConverter, eventProducer);
        ReflectionTestUtils.setField(service, "baseMapper", mock(StockRecordMapper.class));
        when(beanConverter.fromStockRecord(any())).thenReturn(
                StockRecordService.StockRecordDTO.builder().id(9L).code("SR009").build());

        service.upsert(StockRecordService.UpsertReq.builder()
                .stockRecord(StockRecord.builder().code("SR009").build())
                .operator(WebOperator.SYS)
                .build());

        verify(eventProducer).send(eq(CoreEventCode.STOCK_RECORD_CREATED), any(Serializable.class));
    }
}
