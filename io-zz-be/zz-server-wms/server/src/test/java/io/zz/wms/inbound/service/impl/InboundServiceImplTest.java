package io.zz.wms.inbound.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.inbound.dao.InboundItemMapper;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundItem;
import io.zz.wms.inbound.domain.InboundOrder;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.domain.InboundOrder.InboundType;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.processor.impl.ReceiveProcessor;
import io.zz.wms.inbound.service.BeanConverter;
import io.zz.wms.inbound.service.InboundService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 入库动作处理器契约：超收拦截、库存写入经 core RECEIVE、服务按 Action 分发。 */
class InboundServiceImplTest {

    private final InboundService inboundService = mock(InboundService.class);
    private final InboundOrderMapper orderMapper = mock(InboundOrderMapper.class);
    private final InboundItemMapper itemMapper = mock(InboundItemMapper.class);
    private final StockRecordMapper stockRecordMapper = mock(StockRecordMapper.class);
    private final LpnMapper lpnMapper = mock(LpnMapper.class);
    private final StockService stockService = mock(StockService.class);
    private final EventProducer eventProducer = mock(EventProducer.class);

    private ReceiveProcessor receiveProcessor;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, InboundItem.class);
        TableInfoHelper.initTableInfo(assistant, InboundOrder.class);
        TableInfoHelper.initTableInfo(assistant, StockRecord.class);
        TableInfoHelper.initTableInfo(assistant, Lpn.class);
        receiveProcessor = new ReceiveProcessor(inboundService, orderMapper, eventProducer,
                itemMapper, stockRecordMapper, lpnMapper, stockService);
    }

    private InboundService.InboundOrderDTO order() {
        return InboundService.InboundOrderDTO.builder()
                .id(1L).code("IBO00000001").inboundType(InboundType.PURCHASE)
                .status(InboundStatus.ARRIVED).warehouseId(1L).version(0).build();
    }

    private InboundItem item(BigDecimal received) {
        return InboundItem.builder().id(11L).orderId(1L).lineNo(1).skuId(1001L)
                .planQty(new BigDecimal("10")).receivedQty(received).version(0).build();
    }

    private InboundProcessor.ProcessContext context(Map<String, Object> params) {
        return InboundProcessor.ProcessContext.builder()
                .action(InboundProcessor.Action.RECEIVE)
                .order(order())
                .params(params)
                .operator(WebOperator.SYS)
                .build();
    }

    @Test
    void shouldRejectReceiveBeyondPlanQty() {
        when(itemMapper.selectOne(any(Wrapper.class))).thenReturn(item(new BigDecimal("5")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> receiveProcessor.process(context(Map.of("itemId", 11L, "qty", new BigDecimal("6")))));

        assertTrue(ex.getMessage().contains("累计实收不能超过计划量"));
        verify(stockService, never()).process(any());
    }

    @Test
    void shouldReceiveThroughStockActionAndAdvanceStatus() {
        InboundService.InboundOrderDTO receiving = order();
        receiving.setStatus(InboundStatus.RECEIVING);
        receiving.setVersion(1);
        when(itemMapper.selectOne(any(Wrapper.class))).thenReturn(item(BigDecimal.ZERO));
        when(stockService.process(any())).thenReturn(
                StockProcessor.ProcessResult.success(StockProcessor.ChangeDTO.builder().build()));
        when(itemMapper.update(any(Wrapper.class))).thenReturn(1);
        when(orderMapper.update(any(Wrapper.class))).thenReturn(1);
        doReturn(List.of(receiving)).when(inboundService).list(any(InboundService.ListReq.class));

        InboundProcessor.ActionDTO result = receiveProcessor
                .process(context(Map.of("itemId", 11L, "qty", new BigDecimal("4"))))
                .data(InboundProcessor.ActionDTO.class);

        ArgumentCaptor<StockService.ProcessReq> captor =
                ArgumentCaptor.forClass(StockService.ProcessReq.class);
        verify(stockService).process(captor.capture());
        assertEquals(StockProcessor.Action.RECEIVE, captor.getValue().getAction());
        verify(itemMapper).update(any(Wrapper.class));
        verify(eventProducer).send(any(), any());
        assertEquals(InboundStatus.RECEIVING, result.getOrder().getStatus());
    }

    @Test
    void shouldDispatchByAction() {
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        InboundServiceImpl service = spy(new InboundServiceImpl(mock(BeanConverter.class), itemMapper,
                stockRecordMapper, mock(WarehouseMapper.class), mock(SeqnoClient.class),
                eventProducer, applicationContext));
        ReflectionTestUtils.setField(service, "baseMapper", orderMapper);
        doReturn(List.of(order())).when(service).list(any(InboundService.ListReq.class));

        ReceiveProcessor processor = mock(ReceiveProcessor.class);
        when(applicationContext.getBean(ReceiveProcessor.class)).thenReturn(processor);
        when(processor.process(any())).thenReturn(InboundProcessor.ProcessResult.success(
                InboundProcessor.ActionDTO.builder().order(order()).build()));

        InboundProcessor.ProcessResult result = service.process(InboundService.ProcessReq.builder()
                .action(InboundProcessor.Action.RECEIVE)
                .orderId(1L)
                .params(Map.of("itemId", 11L, "qty", new BigDecimal("1")))
                .operator(WebOperator.SYS)
                .build());

        ArgumentCaptor<InboundProcessor.ProcessContext> captor =
                ArgumentCaptor.forClass(InboundProcessor.ProcessContext.class);
        verify(processor).process(captor.capture());
        assertEquals(InboundProcessor.Action.RECEIVE, captor.getValue().getAction());
        assertEquals(1L, captor.getValue().getOrder().getId());
        assertEquals(11L, captor.getValue().getParams().get("itemId"));
        assertTrue(result.data(InboundProcessor.ActionDTO.class).getOrder() != null);
    }
}
