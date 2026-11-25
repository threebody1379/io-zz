package io.zz.wms.stocktake.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.CheckType;
import io.zz.wms.stocktake.domain.StockCheck.ScopeType;
import io.zz.wms.stocktake.domain.StockCheck.StockCheckStatus;
import io.zz.wms.stocktake.domain.StockCheckItem;
import io.zz.wms.stocktake.processor.StockCheckProcessor;
import io.zz.wms.stocktake.service.StockCheckService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 盘点单接口；服务内路径 /stock-check/**，网关前缀 /wms/**。动作端点只做分发。 */
@RestController
@RequestMapping("/stock-check")
@RequiredArgsConstructor
public class StockCheckController {

    private final StockCheckService stockCheckService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "checkTypes", Arrays.stream(CheckType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "scopeTypes", Arrays.stream(ScopeType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(StockCheckStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<StockCheckService.StockCheckDTO> page(@RequestBody StockCheckService.PageReq req) {
        return stockCheckService.page(req);
    }

    @PostMapping("/list")
    public List<StockCheckService.StockCheckDTO> list(@RequestBody StockCheckService.ListReq req) {
        return stockCheckService.list(req);
    }

    @PostMapping("/detail")
    public StockCheckService.StockCheckDTO detail(@RequestBody StockCheckService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedItems(true);
        req.setNeedRecords(true);
        return stockCheckService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /** 实时差异：账面数量取 LPN.totalQty，不读盘点单快照。 */
    @PostMapping("/diff")
    public List<StockCheckService.ItemDiffDTO> diff(@RequestBody StockCheckService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return stockCheckService.diff(req.getId());
    }

    @PostMapping("/upsert")
    public StockCheckService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return stockCheckService.upsert(req.toReq(operator));
    }

    @PostMapping("/generate")
    public StockCheckProcessor.ActionDTO generate(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(StockCheckProcessor.Action.GENERATE, req, operator);
    }

    @PostMapping("/count")
    public StockCheckProcessor.ActionDTO count(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(StockCheckProcessor.Action.COUNT, req, operator);
    }

    @PostMapping("/recount")
    public StockCheckProcessor.ActionDTO recount(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(StockCheckProcessor.Action.RECOUNT, req, operator);
    }

    @PostMapping("/confirm")
    public StockCheckProcessor.ActionDTO confirm(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(StockCheckProcessor.Action.CONFIRM, req, operator);
    }

    @PostMapping("/complete")
    public StockCheckProcessor.ActionDTO complete(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(StockCheckProcessor.Action.COMPLETE, req, operator);
    }

    @PostMapping("/cancel")
    public StockCheckProcessor.ActionDTO cancel(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(StockCheckProcessor.Action.CANCEL, req, operator);
    }

    private StockCheckProcessor.ActionDTO process(StockCheckProcessor.Action action,
                                                   ActionReq req, WebOperator operator) {
        return stockCheckService.process(StockCheckService.ProcessReq.builder()
                        .action(action)
                        .checkId(req.getCheckId())
                        .params(JsonUtil.convert(req, Map.class))
                        .operator(operator)
                        .build())
                .data(StockCheckProcessor.ActionDTO.class);
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        CheckType checkType;
        ScopeType scopeType;
        Long scopeId;
        Long warehouseId;
        StockCheckStatus status;
        Boolean recheckFlag;
        String remark;
        Integer version;
        List<StockCheckItem> items;
        Set<Long> removedItemIds;
        List<String> updateNullFields;

        public StockCheckService.UpsertReq toReq(WebOperator operator) {
            return StockCheckService.UpsertReq.builder()
                    .check(StockCheck.builder()
                            .id(id).code(code).checkType(checkType).scopeType(scopeType).scopeId(scopeId)
                            .warehouseId(warehouseId).status(status).recheckFlag(recheckFlag)
                            .remark(remark).version(version)
                            .build())
                    .items(items)
                    .removedItemIds(removedItemIds)
                    .updateNullFields(updateNullFields)
                    .scene(id == null ? "创建盘点单" : "更新盘点单")
                    .operator(operator)
                    .build();
        }
    }

    /** 盘点动作通用请求：各处理器 Param 只声明自己需要的字段，其余自动忽略。 */
    @Data
    static class ActionReq {
        Long checkId;
        Integer version;
        List<ItemReq> items;
        String reason;
        String remark;
    }

    @Data
    static class ItemReq {
        Long itemId;
        Integer version;
        BigDecimal qty;
        String remark;
        Integer lpnVersion;
    }
}
