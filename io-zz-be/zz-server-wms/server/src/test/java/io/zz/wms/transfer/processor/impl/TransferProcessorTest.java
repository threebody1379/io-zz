package io.zz.wms.transfer.processor.impl;

import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.transfer.dao.TransferItemMapper;
import io.zz.wms.transfer.dao.TransferOrderMapper;
import io.zz.wms.transfer.domain.TransferItem;
import io.zz.wms.transfer.domain.TransferOrder.TransferStatus;
import io.zz.wms.transfer.processor.TransferProcessor;
import io.zz.wms.transfer.service.BeanConverter;
import io.zz.wms.transfer.service.TransferService;
import io.zz.wms.transfer.service.impl.TransferServiceImpl;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 调拨动作契约：明细超计划拦截、两端库存回调、服务按 Action 分发。 */
class TransferProcessorTest {

    private final TransferOrderMapper orderMapper = mock(TransferOrderMapper.class);
    private final TransferItemMapper itemMapper = mock(TransferItemMapper.class);
    private final StockRecordMapper stockRecordMapper = mock(StockRecordMapper.class);
    private final LpnMapper lpnMapper = mock(LpnMapper.class);
    private final StockService stockService = mock(StockService.class);
    private final EventProducer eventProducer = mock(EventProducer.class);
    private final TransferService transferService = mock(TransferService.class);

    private ShipProcessor shipProcessor;
    private ReceiveProcessor receiveProcessor;

    @BeforeEach
    void setUp() {
        shipProcessor = spy(new ShipProcessor(orderMapper, itemMapper, stockRecordMapper, lpnMapper,
                stockService, eventProducer, transferService));
        receiveProcessor = spy(new ReceiveProcessor(orderMapper, itemMapper, stockRecordMapper, lpnMapper,
                stockService, eventProducer, transferService));
    }

    private TransferService.TransferOrderDTO order(TransferStatus status) {
        return TransferService.TransferOrderDTO.builder()
                .id(1L).code("TFO00000001").status(status)
                .fromWarehouseId(1L).toWarehouseId(2L).version(0).build();
    }

    private TransferItem item(BigDecimal shipped, BigDecimal received) {
        return TransferItem.builder().id(11L).orderId(1L).lineNo(1).skuId(1001L)
                .planQty(new BigDecimal("10")).shippedQty(shipped).receivedQty(received).version(0).build();
    }

    private Map<String, Object> shipParams() {
        return Map.of("version", 0, "items", List.of(Map.of(
                "itemId", 11L,
                "lines", List.of(Map.of("lpnId", 50L, "lpnVersion", 2, "qty", new BigDecimal("4"))))));
    }

    private TransferProcessor.ProcessContext context(TransferProcessor.Action action,
                                                      TransferService.TransferOrderDTO order,
                                                      Map<String, Object> params) {
        return TransferProcessor.ProcessContext.builder()
                .action(action).order(order).params(params).operator(WebOperator.SYS).build();
    }

    @Test
    void shouldRejectShipBeyondPlanQty() {
        TransferService.TransferOrderDTO created = order(TransferStatus.CREATED);
        doReturn(0).when(shipProcessor).versionOf(created, 0);
        doReturn(item(new BigDecimal("7"), BigDecimal.ZERO)).when(shipProcessor).requireItem(1L, 11L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> shipProcessor.process(context(TransferProcessor.Action.SHIP, created, shipParams())));

        assertTrue(ex.getMessage().contains("累计实发不能超过计划量"));
        verify(shipProcessor, never()).shipStock(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldShipThroughStockActionAndAdvanceStatus() {
        TransferService.TransferOrderDTO created = order(TransferStatus.CREATED);
        TransferService.TransferOrderDTO shipped = order(TransferStatus.SHIPPED);
        shipped.setVersion(1);
        doReturn(0).when(shipProcessor).versionOf(created, 0);
        doReturn(item(BigDecimal.ZERO, BigDecimal.ZERO)).when(shipProcessor).requireItem(1L, 11L);
        doReturn(StockProcessor.TransferDTO.builder().build()).when(shipProcessor)
                .shipStock(any(), any(), eq(50L), eq(2), eq(new BigDecimal("4")), any(), any());
        doNothing().when(shipProcessor).addShippedQty(any(), any(), any());
        doReturn(shipped).when(shipProcessor).updateOrder(any(), eq(0), any(), any());

        TransferProcessor.ActionDTO result = shipProcessor
                .process(context(TransferProcessor.Action.SHIP, created, shipParams()))
                .data(TransferProcessor.ActionDTO.class);

        verify(shipProcessor).addShippedQty(any(), eq(new BigDecimal("4")), any());
        assertEquals(1, result.getTransferChanges().size());
        assertEquals(TransferStatus.SHIPPED, result.getOrder().getStatus());
    }

    @Test
    void shouldReceiveByPutawayAndComplete() {
        TransferService.TransferOrderDTO before = order(TransferStatus.IN_TRANSIT);
        TransferService.TransferOrderDTO completed = order(TransferStatus.COMPLETED);
        Lpn lpn = Lpn.builder().id(50L).code("LPN00050").warehouseId(2L)
                .totalQty(new BigDecimal("4")).version(3).build();
        Map<String, Object> params = Map.of("version", 0, "items", List.of(Map.of(
                "itemId", 11L,
                "lines", List.of(Map.of("lpnId", 50L, "targetLocationId", 20L)))));
        doReturn(0).when(receiveProcessor).versionOf(before, 0);
        doReturn(item(new BigDecimal("4"), BigDecimal.ZERO)).when(receiveProcessor).requireItem(1L, 11L);
        doReturn(lpn).when(receiveProcessor).requireInTransitLpn(1L, 11L, 50L);
        doReturn(StockProcessor.ChangeDTO.builder().build()).when(receiveProcessor)
                .receiveStock(any(), any(), any(), eq(20L), any(), any());
        doNothing().when(receiveProcessor).addReceivedQty(any(), any(), any());
        doReturn(true).when(receiveProcessor).allReceived(1L);
        doReturn(false).when(receiveProcessor).hasInTransitLpn(1L);
        doReturn(completed).when(receiveProcessor).updateOrder(any(), eq(0), any(), any());

        TransferProcessor.ActionDTO result = receiveProcessor
                .process(context(TransferProcessor.Action.RECEIVE, before, params))
                .data(TransferProcessor.ActionDTO.class);

        verify(receiveProcessor).addReceivedQty(any(), eq(new BigDecimal("4")), any());
        assertEquals(1, result.getStockChanges().size());
        assertEquals(TransferStatus.COMPLETED, result.getOrder().getStatus());
    }

    @Test
    void shouldUseTransferShipCoreAction() {
        when(stockService.process(any())).thenReturn(
                StockProcessor.ProcessResult.success(StockProcessor.TransferDTO.builder().build()));

        shipProcessor.shipStock(order(TransferStatus.CREATED), item(BigDecimal.ZERO, BigDecimal.ZERO),
                50L, 2, new BigDecimal("4"), "发运", WebOperator.SYS);

        ArgumentCaptor<StockService.ProcessReq> captor = ArgumentCaptor.forClass(StockService.ProcessReq.class);
        verify(stockService).process(captor.capture());
        assertEquals(StockProcessor.Action.TRANSFER_SHIP, captor.getValue().getAction());
        assertEquals(50L, captor.getValue().getLpnId());
        assertEquals(2, captor.getValue().getParams().get("version"));
        assertEquals("TRANSFER", captor.getValue().getParams().get("sourceType"));
    }

    @Test
    void shouldDispatchByAction() {
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        TransferServiceImpl service = spy(new TransferServiceImpl(mock(BeanConverter.class),
                mock(TransferItemMapper.class), mock(StockRecordMapper.class), mock(WarehouseMapper.class),
                mock(SeqnoClient.class), mock(EventProducer.class), applicationContext));
        ReflectionTestUtils.setField(service, "baseMapper", mock(TransferOrderMapper.class));
        doReturn(List.of(order(TransferStatus.CREATED)))
                .when(service).list(any(TransferService.ListReq.class));
        ShipProcessor processor = mock(ShipProcessor.class);
        when(applicationContext.getBean(ShipProcessor.class)).thenReturn(processor);
        when(processor.process(any())).thenReturn(TransferProcessor.ProcessResult.success(
                TransferProcessor.ActionDTO.builder().order(order(TransferStatus.SHIPPED)).build()));

        TransferProcessor.ProcessResult result = service.process(TransferService.ProcessReq.builder()
                .action(TransferProcessor.Action.SHIP)
                .orderId(1L)
                .params(shipParams())
                .operator(WebOperator.SYS)
                .build());

        ArgumentCaptor<TransferProcessor.ProcessContext> captor =
                ArgumentCaptor.forClass(TransferProcessor.ProcessContext.class);
        verify(processor).process(captor.capture());
        assertEquals(TransferProcessor.Action.SHIP, captor.getValue().getAction());
        assertEquals(1L, captor.getValue().getOrder().getId());
        assertTrue(result.data(TransferProcessor.ActionDTO.class).getOrder() != null);
    }
}
