package io.zz.ecs.wms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.wms.entity.Inventory;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.support.common.enums.EnableEnum;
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
 * 商品库存台账管理端接口。
 */
@RestController
@RequestMapping("/wms/inventory")
@RequiredArgsConstructor
public class InventoryController {
    private final InventoryService inventoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<InventoryService.InventoryDTO> page(@RequestBody InventoryService.PageReq req) {
        return inventoryService.page(req);
    }

    @PostMapping("/list")
    public List<InventoryService.InventoryDTO> list(@RequestBody InventoryService.ListReq req) {
        return inventoryService.list(req);
    }

    @PostMapping("/detail")
    public InventoryService.InventoryDTO detail(@RequestBody InventoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return inventoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody InventoryService.StatReq req) {
        return inventoryService.stat(req);
    }

    @PostMapping("/upsert")
    public InventoryService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return inventoryService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        Long skuId;
        String skuCode;
        String skuName;
        Long warehouseId;
        String warehouseName;
        BigDecimal availableQty;
        BigDecimal lockedQty;
        BigDecimal totalQty;
        BigDecimal safetyStock;
        EnableEnum status;
        Long orgId;
        String orgName;

        public InventoryService.UpsertReq toReq(WebOperator operator) {
            return InventoryService.UpsertReq.builder()
                    .inventory(Inventory.builder()
                            .id(id)
                            .code(code)
                            .skuId(skuId)
                            .skuCode(skuCode)
                            .skuName(skuName)
                            .warehouseId(warehouseId)
                            .warehouseName(warehouseName)
                            .availableQty(availableQty)
                            .lockedQty(lockedQty)
                            .totalQty(totalQty)
                            .safetyStock(safetyStock)
                            .status(status)
                            .orgId(orgId)
                            .orgName(orgName)
                            .build())
                    .scene("更新库存台账")
                    .operator(operator)
                    .build();
        }
    }
}
