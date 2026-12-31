package io.zz.wms.core.service;

import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.processor.StockProcessor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 库存服务：只保留统一分发明口与唯一数量写原语，业务编排全部下沉到 processor。
 * <p>
 * 范式参考 TicketService#process 与 InventoryService#applyQty：
 * process 按 Action 取处理器（同事务），处理器只做校验 / 编排 / 流水与事件，
 * 数量变更统一回调 {@link #applyQty(ApplyQtyParam)}（LPN version CAS）。
 */
public interface StockService {

    /** 统一写入口：按 Action 分发处理器，处理器异常表达失败。 */
    StockProcessor.ProcessResult process(ProcessReq req);

    /** 唯一 LPN 数量写原语：version CAS + 数量增减，不写流水（流水由处理器落库）。 */
    QtyDTO applyQty(ApplyQtyParam param);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        StockProcessor.Action action;
        /** 除 RECEIVE / UNFREEZE 外，入口按该 id 预加载 LPN */
        Long lpnId;
        /** 动作参数：请求体原样传入，处理器按需解析自己的 Param */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ApplyQtyParam {
        Long lpnId;
        /** 前端期望版本；为空取当前库内版本做 CAS */
        Integer version;
        BigDecimal availableDelta;
        BigDecimal lockedDelta;
        BigDecimal frozenDelta;
        BigDecimal totalDelta;
        Long locationId;
        String locationCode;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class QtyDTO {
        Lpn before;
        Lpn after;
    }
}
