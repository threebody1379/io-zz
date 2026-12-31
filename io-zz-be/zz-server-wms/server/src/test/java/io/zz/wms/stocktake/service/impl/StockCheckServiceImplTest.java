package io.zz.wms.stocktake.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.LocationMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.dao.ZoneMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockRecordService;
import io.zz.wms.stocktake.dao.StockCheckItemMapper;
import io.zz.wms.stocktake.dao.StockCheckMapper;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.StockCheckStatus;
import io.zz.wms.stocktake.domain.StockCheckItem;
import io.zz.wms.stocktake.processor.StockCheckFlowSupport;
import io.zz.wms.stocktake.processor.StockCheckProcessor;
import io.zz.wms.stocktake.processor.impl.ConfirmProcessor;
import io.zz.wms.stocktake.service.BeanConverter;
import io.zz.wms.stocktake.service.StockCheckService;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 盘点动作契约：动态差异必须复盘、确认按实时账面调账、服务按 Action 分发。 */
class StockCheckServiceImplTest {

    private final StockCheckMapper checkMapper = mock(StockCheckMapper.class);
    private final StockCheckFlowSupport flow = mock(StockCheckFlowSupport.class);
    private ConfirmProcessor confirmProcessor;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StockCheck.class);
        TableInfoHelper.initTableInfo(assistant, StockCheckItem.class);
        TableInfoHelper.initTableInfo(assistant, Lpn.class);
        TableInfoHelper.initTableInfo(assistant, StockRecord.class);
        confirmProcessor = new ConfirmProcessor(flow);
    }

    private StockCheckService.StockCheckDTO check(StockCheckStatus status) {
        return StockCheckService.StockCheckDTO.builder()
                .id(1L).code("SCK00000001").warehouseId(1L)
                .checkType(StockCheck.CheckType.DYNAMIC).scopeType(StockCheck.ScopeType.WAREHOUSE)
                .status(status).version(0).build();
    }

    private StockCheckItem item() {
        return StockCheckItem.builder().id(11L).checkId(1L).lineNo(1)
                .lpnId(50L).skuId(1001L).actualQty(new BigDecimal("9")).version(0).build();
    }

    private Lpn lpn() {
        return Lpn.builder().id(50L).code("LPN00050").warehouseId(1L)
                .totalQty(new BigDecimal("10")).availableQty(new BigDecimal("10")).version(2).build();
    }

    private StockCheckProcessor.ProcessContext context(StockCheckService.StockCheckDTO check,
                                                       Map<String, Object> params) {
        return StockCheckProcessor.ProcessContext.builder()
                .action(StockCheckProcessor.Action.CONFIRM)
                .check(check)
                .params(params)
                .operator(WebOperator.SYS)
                .build();
    }

    private Map<String, Object> confirmParams() {
        return Map.of("version", 0, "items", List.of(Map.of("itemId", 11L)), "reason", "月度盘点");
    }

    @Test
    void shouldRejectDynamicDiffWithoutRecount() {
        var check = check(StockCheckStatus.RECOUNTING);
        var item = item();
        when(flow.versionOf(check, 0)).thenReturn(0);
        when(flow.itemsOfCheck(1L)).thenReturn(List.of(item));
        when(flow.requireLpn(item, 1L)).thenReturn(lpn());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> confirmProcessor.process(context(check, confirmParams())));

        assertTrue(ex.getMessage().contains("必须先复盘再确认"));
        verify(flow, never()).adjust(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldAdjustByLiveDiffAndConfirm() {
        var before = check(StockCheckStatus.RECOUNTING);
        before.setRecheckFlag(true);
        var item = item();
        var lpn = lpn();
        var after = check(StockCheckStatus.CONFIRMED);
        when(flow.versionOf(before, 0)).thenReturn(0);
        when(flow.itemsOfCheck(1L)).thenReturn(List.of(item));
        when(flow.requireLpn(item, 1L)).thenReturn(lpn);
        when(flow.adjust(eq(before), any(), eq(2), eq("月度盘点"), any(), any()))
                .thenReturn(StockProcessor.ChangeDTO.builder()
                        .stockRecord(StockRecordService.StockRecordDTO.builder().id(99L).build())
                        .build());
        when(flow.updateCheck(eq(before), eq(0), any(), any())).thenReturn(after);

        StockCheckProcessor.ActionDTO result = confirmProcessor
                .process(context(before, confirmParams()))
                .data(StockCheckProcessor.ActionDTO.class);

        ArgumentCaptor<StockCheckService.ItemDiffDTO> captor =
                ArgumentCaptor.forClass(StockCheckService.ItemDiffDTO.class);
        verify(flow).adjust(eq(before), captor.capture(), eq(2), eq("月度盘点"), any(), any());
        assertEquals(0, new BigDecimal("10").compareTo(captor.getValue().getBookQty()));
        assertEquals(0, new BigDecimal("-1").compareTo(captor.getValue().getDiffQty()));
        assertEquals(1, result.getChanges().size());
        assertEquals(StockCheckStatus.CONFIRMED, result.getCheck().getStatus());
    }

    @Test
    void shouldPreferRecheckQtyWhenRecountFlagSet() {
        var check = check(StockCheckStatus.RECOUNTING);
        check.setRecheckFlag(true);
        var item = item();
        item.setRecheckQty(new BigDecimal("9.500"));

        StockCheckService.ItemDiffDTO diff = StockCheckFlowSupport.diff(check, item, lpn());

        assertEquals(new BigDecimal("-0.500"), diff.getDiffQty());
        assertEquals(0, new BigDecimal("9.500").compareTo(diff.getPhysicalQty()));
    }

    @Test
    void shouldDispatchByAction() {
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        StockCheckServiceImpl service = spy(new StockCheckServiceImpl(
                mock(BeanConverter.class), mock(StockCheckItemMapper.class), mock(WarehouseMapper.class),
                mock(ZoneMapper.class), mock(LocationMapper.class), mock(LpnMapper.class),
                mock(StockRecordMapper.class), mock(SeqnoClient.class), mock(EventProducer.class),
                applicationContext));
        ReflectionTestUtils.setField(service, "baseMapper", checkMapper);
        doReturn(List.of(check(StockCheckStatus.COUNTING)))
                .when(service).list(any(StockCheckService.ListReq.class));
        ConfirmProcessor processor = mock(ConfirmProcessor.class);
        when(applicationContext.getBean(ConfirmProcessor.class)).thenReturn(processor);
        when(processor.process(any())).thenReturn(StockCheckProcessor.ProcessResult.success(
                StockCheckProcessor.ActionDTO.builder().check(check(StockCheckStatus.CONFIRMED)).build()));

        StockCheckProcessor.ProcessResult result = service.process(StockCheckService.ProcessReq.builder()
                .action(StockCheckProcessor.Action.CONFIRM)
                .checkId(1L)
                .params(confirmParams())
                .operator(WebOperator.SYS)
                .build());

        ArgumentCaptor<StockCheckProcessor.ProcessContext> captor =
                ArgumentCaptor.forClass(StockCheckProcessor.ProcessContext.class);
        verify(processor).process(captor.capture());
        assertEquals(StockCheckProcessor.Action.CONFIRM, captor.getValue().getAction());
        assertEquals(1L, captor.getValue().getCheck().getId());
        assertTrue(result.data(StockCheckProcessor.ActionDTO.class).getCheck() != null);
    }
}
