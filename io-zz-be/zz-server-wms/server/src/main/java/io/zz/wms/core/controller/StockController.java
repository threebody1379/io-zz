package io.zz.wms.core.controller;

import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.domain.Lpn.LpnType;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/** 库存变更入口：Controller 只把请求体转成 ProcessReq，业务编排由对应 processor 完成。 */
@RestController
@RequestMapping("/stock")
@RequiredArgsConstructor
public class StockController {
    private final StockService stockService;

    @PostMapping("/receive")
    public StockProcessor.ChangeDTO receive(@RequestBody @Validated ReceiveReq req, WebOperator operator) {
        return process(StockProcessor.Action.RECEIVE, req, null, operator);
    }

    @PostMapping("/putaway")
    public StockProcessor.ChangeDTO putaway(@RequestBody @Validated ChangeReq req, WebOperator operator) {
        return process(StockProcessor.Action.PUTAWAY, req, req.getLpnId(), operator);
    }

    @PostMapping("/move")
    public StockProcessor.ChangeDTO move(@RequestBody @Validated ChangeReq req, WebOperator operator) {
        return process(StockProcessor.Action.MOVE, req, req.getLpnId(), operator);
    }

    @PostMapping("/reserve")
    public StockProcessor.ChangeDTO reserve(@RequestBody @Validated ChangeReq req, WebOperator operator) {
        return process(StockProcessor.Action.ORDER_RESERVE, req, req.getLpnId(), operator);
    }

    @PostMapping("/release")
    public StockProcessor.ChangeDTO release(@RequestBody @Validated ChangeReq req, WebOperator operator) {
        return process(StockProcessor.Action.ORDER_RELEASE, req, req.getLpnId(), operator);
    }

    @PostMapping("/ship")
    public StockProcessor.ChangeDTO ship(@RequestBody @Validated ChangeReq req, WebOperator operator) {
        return process(StockProcessor.Action.ORDER_SHIP, req, req.getLpnId(), operator);
    }

    @PostMapping("/adjust")
    public StockProcessor.ChangeDTO adjust(@RequestBody @Validated AdjustReq req, WebOperator operator) {
        return process(StockProcessor.Action.ADJUST, req, req.getLpnId(), operator);
    }

    @PostMapping("/freeze")
    public StockProcessor.ChangeDTO freeze(@RequestBody @Validated FreezeReq req, WebOperator operator) {
        return process(StockProcessor.Action.FREEZE, req, req.getLpnId(), operator);
    }

    @PostMapping("/unfreeze")
    public StockProcessor.ChangeDTO unfreeze(@RequestBody @Validated UnfreezeReq req, WebOperator operator) {
        return process(StockProcessor.Action.UNFREEZE, req, null, operator);
    }

    /** 请求体原样进 params，动作私有字段由各 processor 的 Param 解析。 */
    private StockProcessor.ChangeDTO process(StockProcessor.Action action, Object body,
                                             Long lpnId, WebOperator operator) {
        return stockService.process(StockService.ProcessReq.builder()
                        .action(action)
                        .lpnId(lpnId)
                        .params(JsonUtil.convert(body, Map.class))
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    @Data
    static class ReceiveReq {
        String code;
        LpnType lpnType;
        Long warehouseId;
        Long locationId;
        Long skuId;
        String skuCode;
        String skuName;
        String batchNo;
        LocalDate productionDate;
        LocalDate expiryDate;
        BigDecimal unitWeight;
        BigDecimal unitVolume;
        BigDecimal qty;
        StockBizType bizType;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }

    @Data
    static class ChangeReq {
        Long lpnId;
        BigDecimal qty;
        Integer version;
        Long targetLocationId;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }

    @Data
    static class AdjustReq {
        Long lpnId;
        BigDecimal deltaQty;
        Integer version;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }

    @Data
    static class FreezeReq {
        Long lpnId;
        BigDecimal freezeQty;
        Integer version;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String reason;
        String relatedOrderNo;
        String remark;
    }

    @Data
    static class UnfreezeReq {
        Long freezeId;
        BigDecimal qty;
        Integer version;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String reason;
        String remark;
    }
}
