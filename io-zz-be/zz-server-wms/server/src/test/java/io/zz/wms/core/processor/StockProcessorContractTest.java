package io.zz.wms.core.processor;

import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.processor.impl.OrderReserveProcessor;
import io.zz.wms.core.processor.impl.ReceiveProcessor;
import io.zz.wms.core.service.LpnService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 动作分发契约单测：Action 指向、预加载标志、私有 Param 解析与强类型结果。 */
class StockProcessorContractTest {

    @Test
    void everyActionShouldPointToMatchingProcessorType() {
        Set<Class<?>> processors = new HashSet<>();
        for (StockProcessor.Action action : StockProcessor.Action.values()) {
            assertTrue(StockProcessor.class.isAssignableFrom(action.getProcessor()),
                    "库存动作未指向 StockProcessor 实现: " + action);
            assertTrue(processors.add(action.getProcessor()), "库存动作重复绑定处理器: " + action);
            if (action == StockProcessor.Action.RECEIVE || action == StockProcessor.Action.UNFREEZE) {
                assertFalse(action.isLoadLpn(), action + " 不应预加载 LPN");
            } else {
                assertTrue(action.isLoadLpn(), action + " 应预加载 LPN");
            }
        }
    }

    @Test
    void shouldParseActionParams() {
        StockProcessor.ProcessContext reserve = StockProcessor.ProcessContext.builder()
                .action(StockProcessor.Action.ORDER_RESERVE)
                .params(Map.of(
                        "qty", new BigDecimal("10.500"),
                        "version", 3,
                        "sourceType", "OUTBOUND",
                        "sourceId", 11,
                        "sourceItemId", 12,
                        "relatedOrderNo", "OBO00000001"))
                .operator(WebOperator.SYS)
                .build();
        OrderReserveProcessor.Param reserveParam = reserve.params(OrderReserveProcessor.Param.class);
        assertEquals(new BigDecimal("10.500"), reserveParam.getQty());
        assertEquals(3, reserveParam.getVersion());
        assertEquals(SourceType.OUTBOUND, reserveParam.getSourceType());
        assertEquals(11L, reserveParam.getSourceId());
        assertEquals(12L, reserveParam.getSourceItemId());
        assertEquals("OBO00000001", reserveParam.getRelatedOrderNo());

        StockProcessor.ProcessContext receive = StockProcessor.ProcessContext.builder()
                .action(StockProcessor.Action.RECEIVE)
                .params(Map.of("warehouseId", 1, "skuId", 1001, "qty", 5))
                .operator(WebOperator.SYS)
                .build();
        ReceiveProcessor.Param receiveParam = receive.params(ReceiveProcessor.Param.class);
        assertEquals(1L, receiveParam.getWarehouseId());
        assertEquals(1001L, receiveParam.getSkuId());
        assertEquals(new BigDecimal("5"), receiveParam.getQty());
    }

    @Test
    void shouldReturnTypedResult() {
        StockProcessor.ChangeDTO dto = StockProcessor.ChangeDTO.builder()
                .lpn(LpnService.LpnDTO.builder().id(1L).build())
                .build();
        StockProcessor.ProcessResult result = StockProcessor.ProcessResult.success(dto);
        assertTrue(result.getSuccess());
        assertSame(dto, result.data(StockProcessor.ChangeDTO.class));
    }
}
