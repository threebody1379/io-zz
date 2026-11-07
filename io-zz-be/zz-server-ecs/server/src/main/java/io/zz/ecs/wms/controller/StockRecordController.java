package io.zz.ecs.wms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.wms.entity.StockRecord.StockBizType;
import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.ecs.wms.service.StockRecordService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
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

/**
 * 出入库流水管理端接口（append-only，提供 record 写入而非 upsert）。
 * record 经由 InventoryService.process 完成「台账原子变更 + 流水落库」。
 */
@RestController
@RequestMapping("/wms/stock-record")
@RequiredArgsConstructor
public class StockRecordController {
    private final StockRecordService stockRecordService;
    private final InventoryService inventoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> bizTypes = Arrays.stream(StockBizType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> directions = List.of(
                WebOption.builder().code("IN").name("实物入").build(),
                WebOption.builder().code("OUT").name("实物出").build(),
                WebOption.builder().code("NONE").name("状态变更").build());
        return Map.of("bizTypes", bizTypes, "directions", directions);
    }

    @PostMapping("/page")
    public IPage<StockRecordService.StockRecordDTO> page(@RequestBody StockRecordService.PageReq req) {
        return stockRecordService.page(req);
    }

    @PostMapping("/list")
    public List<StockRecordService.StockRecordDTO> list(@RequestBody StockRecordService.ListReq req) {
        return stockRecordService.list(req);
    }

    @PostMapping("/detail")
    public StockRecordService.StockRecordDTO detail(@RequestBody StockRecordService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return stockRecordService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody StockRecordService.StatReq req) {
        return stockRecordService.stat(req);
    }

    @PostMapping("/record")
    public InventoryProcessor.ProcessResult record(@RequestBody @Validated RecordReq req, WebOperator operator) {
        // 手动记录变动：若 (仓库,SKU) 台账不存在则自动预建（数量0），使变动可正常记账
        inventoryService.ensureInventory(req.getWarehouseId(), req.getSkuId(), operator);
        return inventoryService.process(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class RecordReq {
        Long warehouseId;
        Long skuId;
        StockBizType bizType;
        BigDecimal changeQty;
        String relatedOrderNo;
        String remark;

        public InventoryService.ProcessReq toReq(WebOperator operator) {
            return InventoryService.ProcessReq.builder()
                    .warehouseId(warehouseId)
                    .skuId(skuId)
                    .action(InventoryProcessor.Action.valueOf(bizType.name()))
                    .bizType(bizType)
                    .bizNo(relatedOrderNo)
                    .qty(changeQty)
                    .remark(remark)
                    .operator(operator)
                    .build();
        }
    }
}
