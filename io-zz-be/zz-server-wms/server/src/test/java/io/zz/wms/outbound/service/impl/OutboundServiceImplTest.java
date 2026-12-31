package io.zz.wms.outbound.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.outbound.dao.CheckTaskMapper;
import io.zz.wms.outbound.dao.OutboundItemMapper;
import io.zz.wms.outbound.dao.OutboundOrderMapper;
import io.zz.wms.outbound.dao.PickTaskMapper;
import io.zz.wms.outbound.domain.CheckTask;
import io.zz.wms.outbound.domain.OutboundItem;
import io.zz.wms.outbound.domain.OutboundOrder;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundType;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.processor.impl.AllocateProcessor;
import io.zz.wms.outbound.service.BeanConverter;
import io.zz.wms.outbound.service.OutboundService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

/** 出库动作处理器契约：缺货拦截、分配经 core ORDER_RESERVE 并生成拣货任务、服务按 Action 分发。 */
class OutboundServiceImplTest {

    private final OutboundService outboundService = mock(OutboundService.class);
    private final OutboundOrderMapper orderMapper = mock(OutboundOrderMapper.class);
    private final OutboundItemMapper itemMapper = mock(OutboundItemMapper.class);
    private final PickTaskMapper pickTaskMapper = mock(PickTaskMapper.class);
    private final CheckTaskMapper checkTaskMapper = mock(CheckTaskMapper.class);
    private final StockRecordMapper stockRecordMapper = mock(StockRecordMapper.class);
    private final LpnMapper lpnMapper = mock(LpnMapper.class);
    private final WarehouseMapper warehouseMapper = mock(WarehouseMapper.class);
    private final StockService stockService = mock(StockService.class);
    private final SeqnoClient seqnoClient = mock(SeqnoClient.class);
    private final EventProducer eventProducer = mock(EventProducer.class);

    private AllocateProcessor allocateProcessor;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, OutboundOrder.class);
        TableInfoHelper.initTableInfo(assistant, OutboundItem.class);
        TableInfoHelper.initTableInfo(assistant, PickTask.class);
        TableInfoHelper.initTableInfo(assistant, CheckTask.class);
        TableInfoHelper.initTableInfo(assistant, Lpn.class);
        TableInfoHelper.initTableInfo(assistant, StockRecord.class);
        allocateProcessor = new AllocateProcessor(outboundService, orderMapper, itemMapper, pickTaskMapper,
                checkTaskMapper, stockRecordMapper, eventProducer, lpnMapper, stockService, seqnoClient);
    }

    private OutboundService.OutboundOrderDTO order() {
        return OutboundService.OutboundOrderDTO.builder()
                .id(1L).code("OBO00000001").outboundType(OutboundType.SALE)
                .status(OutboundStatus.CREATED).warehouseId(1L).version(0).build();
    }

    private OutboundService.OutboundOrderDTO allocatedOrder() {
        OutboundService.OutboundOrderDTO order = order();
        order.setStatus(OutboundStatus.ALLOCATED);
        order.setVersion(1);
        return order;
    }

    private OutboundItem item() {
        return OutboundItem.builder().id(11L).orderId(1L).lineNo(1).skuId(1001L)
                .skuCode("SKU-1001").skuName("示例物料")
                .planQty(new BigDecimal("10")).pickedQty(BigDecimal.ZERO)
                .checkedQty(BigDecimal.ZERO).version(0).build();
    }

    private Lpn lpn() {
        return Lpn.builder().id(21L).code("WLP000001").warehouseId(1L).locationId(5L)
                .locationCode("A-01-01").skuId(1001L).skuCode("SKU-1001").skuName("示例物料")
                .availableQty(new BigDecimal("10")).version(0).build();
    }

    private OutboundProcessor.ProcessContext context() {
        return OutboundProcessor.ProcessContext.builder()
                .action(OutboundProcessor.Action.ALLOCATE)
                .order(order())
                .params(Map.of("version", 0))
                .operator(WebOperator.SYS)
                .build();
    }

    private void stubAllocatedOrder() {
        when(orderMapper.update(any(Wrapper.class))).thenReturn(1);
        doReturn(List.of(allocatedOrder())).when(outboundService).list(any(OutboundService.ListReq.class));
    }

    @Test
    void shouldRejectAllocateWhenAvailableStockShort() {
        stubAllocatedOrder();
        when(itemMapper.selectList(any(Wrapper.class))).thenReturn(List.of(item()));
        when(pickTaskMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(lpnMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> allocateProcessor.process(context()));

        assertTrue(ex.getMessage().contains("可用库存不足"));
        verify(stockService, never()).process(any());
        verify(pickTaskMapper, never()).insert(any(PickTask.class));
    }

    @Test
    void shouldReserveThroughStockActionAndCreatePickTask() {
        stubAllocatedOrder();
        when(itemMapper.selectList(any(Wrapper.class))).thenReturn(List.of(item()));
        when(pickTaskMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(lpnMapper.selectList(any(Wrapper.class))).thenReturn(List.of(lpn()));
        when(stockService.process(any())).thenReturn(
                StockProcessor.ProcessResult.success(StockProcessor.ChangeDTO.builder().build()));
        when(seqnoClient.next(PickTask.SEQNO_SCENE)).thenReturn("PKT00000001");

        OutboundProcessor.ActionDTO result = allocateProcessor.process(context())
                .data(OutboundProcessor.ActionDTO.class);

        ArgumentCaptor<StockService.ProcessReq> captor =
                ArgumentCaptor.forClass(StockService.ProcessReq.class);
        verify(stockService).process(captor.capture());
        assertEquals(StockProcessor.Action.ORDER_RESERVE, captor.getValue().getAction());
        verify(pickTaskMapper).insert(any(PickTask.class));
        verify(eventProducer).send(any(), any());
        assertEquals(OutboundStatus.ALLOCATED, result.getOrder().getStatus());
        assertEquals(1, result.getChanges().size());
    }

    @Test
    void shouldDispatchByAction() {
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        OutboundServiceImpl service = spy(new OutboundServiceImpl(mock(BeanConverter.class), itemMapper,
                pickTaskMapper, checkTaskMapper, stockRecordMapper, warehouseMapper, seqnoClient,
                eventProducer, applicationContext));
        ReflectionTestUtils.setField(service, "baseMapper", orderMapper);
        doReturn(List.of(order())).when(service).list(any(OutboundService.ListReq.class));

        AllocateProcessor processor = mock(AllocateProcessor.class);
        when(applicationContext.getBean(AllocateProcessor.class)).thenReturn(processor);
        when(processor.process(any())).thenReturn(OutboundProcessor.ProcessResult.success(
                OutboundProcessor.ActionDTO.builder().order(order()).build()));

        OutboundProcessor.ProcessResult result = service.process(OutboundService.ProcessReq.builder()
                .action(OutboundProcessor.Action.ALLOCATE)
                .orderId(1L)
                .params(Map.of("version", 0))
                .operator(WebOperator.SYS)
                .build());

        ArgumentCaptor<OutboundProcessor.ProcessContext> captor =
                ArgumentCaptor.forClass(OutboundProcessor.ProcessContext.class);
        verify(processor).process(captor.capture());
        assertEquals(OutboundProcessor.Action.ALLOCATE, captor.getValue().getAction());
        assertEquals(1L, captor.getValue().getOrder().getId());
        assertEquals(0, captor.getValue().getParams().get("version"));
        assertTrue(result.data(OutboundProcessor.ActionDTO.class).getOrder() != null);
    }
}
