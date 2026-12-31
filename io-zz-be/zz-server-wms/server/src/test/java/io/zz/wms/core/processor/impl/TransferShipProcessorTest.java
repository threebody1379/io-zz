package io.zz.wms.core.processor.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.domain.StockRecord.WarehouseSnapshot;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.LpnService;
import io.zz.wms.core.service.StockRecordService;
import io.zz.wms.core.service.StockService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 调拨发运库存契约：只扣可用量，调入仓生成在途 LPN，两端各写一条流水。 */
class TransferShipProcessorTest {

    private final LpnMapper lpnMapper = mock(LpnMapper.class);
    private final WarehouseMapper warehouseMapper = mock(WarehouseMapper.class);
    private final StockService stockService = mock(StockService.class);
    private final StockRecordService stockRecordService = mock(StockRecordService.class);
    private final SeqnoClient seqnoClient = mock(SeqnoClient.class);
    private final BeanConverter beanConverter = mock(BeanConverter.class);
    private final EventProducer eventProducer = mock(EventProducer.class);

    private TransferShipProcessor processor;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Lpn.class);
        processor = spy(new TransferShipProcessor());
        ReflectionTestUtils.setField(processor, "lpnMapper", lpnMapper);
        ReflectionTestUtils.setField(processor, "warehouseMapper", warehouseMapper);
        ReflectionTestUtils.setField(processor, "stockService", stockService);
        ReflectionTestUtils.setField(processor, "stockRecordService", stockRecordService);
        ReflectionTestUtils.setField(processor, "seqnoClient", seqnoClient);
        ReflectionTestUtils.setField(processor, "beanConverter", beanConverter);
        ReflectionTestUtils.setField(processor, "eventProducer", eventProducer);
        doReturn(WarehouseSnapshot.builder().build()).when(processor).warehouseSnapshot(anyLong());
        when(beanConverter.fromLpn(any())).thenReturn(LpnService.LpnDTO.builder().build());
        when(stockRecordService.upsert(any())).thenAnswer(invocation -> StockRecordService.UpsertDTO.builder()
                .stockRecord(StockRecordService.StockRecordDTO.builder().build()).build());
    }

    private Lpn source() {
        return Lpn.builder().id(50L).code("LPN00050").warehouseId(1L)
                .skuId(1001L).skuCode("SKU-1001").skuName("示例物料")
                .availableQty(new BigDecimal("10")).lockedQty(BigDecimal.ZERO)
                .frozenQty(BigDecimal.ZERO).totalQty(new BigDecimal("10")).version(2).build();
    }

    private Map<String, Object> params(BigDecimal qty) {
        return Map.of("version", 2, "qty", qty,
                "fromWarehouseId", 1L, "toWarehouseId", 2L,
                "sourceId", 1L, "sourceItemId", 11L, "relatedOrderNo", "TFO00000001");
    }

    private StockProcessor.ProcessContext context(BigDecimal qty) {
        return StockProcessor.ProcessContext.builder()
                .action(StockProcessor.Action.TRANSFER_SHIP)
                .lpn(source())
                .params(params(qty))
                .operator(WebOperator.SYS)
                .build();
    }

    @Test
    void shouldRejectQtyBeyondAvailable() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> processor.process(context(new BigDecimal("11"))));

        assertTrue(ex.getMessage().contains("调拨数量不能超过 LPN 可用数量"));
        verify(stockService, never()).applyQty(any());
        verify(lpnMapper, never()).insert(any(Lpn.class));
    }

    @Test
    void shouldCreateInTransitLpnAndWriteTwoRecords() {
        Lpn after = source();
        after.setAvailableQty(new BigDecimal("6"));
        after.setTotalQty(new BigDecimal("6"));
        after.setVersion(3);
        when(stockService.applyQty(any())).thenReturn(StockService.QtyDTO.builder()
                .before(source()).after(after).build());
        when(warehouseMapper.selectById(2L)).thenReturn(Warehouse.builder()
                .id(2L).name("调入仓").status(EnableEnum.ENABLE).build());
        when(seqnoClient.next(anyString())).thenReturn("LPN00051");
        when(lpnMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        StockProcessor.TransferDTO result = processor.process(context(new BigDecimal("4")))
                .data(StockProcessor.TransferDTO.class);

        ArgumentCaptor<StockService.ApplyQtyParam> qtyCaptor =
                ArgumentCaptor.forClass(StockService.ApplyQtyParam.class);
        verify(stockService).applyQty(qtyCaptor.capture());
        assertEquals(0, new BigDecimal("-4").compareTo(qtyCaptor.getValue().getAvailableDelta()));
        assertEquals(0, new BigDecimal("-4").compareTo(qtyCaptor.getValue().getTotalDelta()));
        assertEquals(0, BigDecimal.ZERO.compareTo(qtyCaptor.getValue().getLockedDelta()));

        ArgumentCaptor<Lpn> lpnCaptor = ArgumentCaptor.forClass(Lpn.class);
        verify(lpnMapper).insert(lpnCaptor.capture());
        assertEquals("LPN00051", lpnCaptor.getValue().getCode());
        assertEquals(2L, lpnCaptor.getValue().getWarehouseId());
        assertNull(lpnCaptor.getValue().getLocationId());
        assertEquals(0, new BigDecimal("4").compareTo(lpnCaptor.getValue().getTotalQty()));

        ArgumentCaptor<StockRecordService.UpsertReq> recordCaptor =
                ArgumentCaptor.forClass(StockRecordService.UpsertReq.class);
        verify(stockRecordService, times(2)).upsert(recordCaptor.capture());
        List<StockBizType> bizTypes = recordCaptor.getAllValues().stream()
                .map(req -> req.getStockRecord().getBizType()).toList();
        assertEquals(List.of(StockBizType.TRANSFER_OUT, StockBizType.TRANSFER_IN), bizTypes);
        assertEquals(11L, recordCaptor.getAllValues().get(0).getStockRecord().getSourceItemId());
        assertEquals(11L, recordCaptor.getAllValues().get(1).getStockRecord().getSourceItemId());
        assertTrue(result.getTargetRecord() != null);
    }
}
