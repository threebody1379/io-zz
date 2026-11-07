package io.zz.ecs.wms.processor.impl;

import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.ecs.wms.service.StockRecordService;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

/**
 * 库存处理器基类：统一「校验 -> applyQty 原子变更 -> 写流水」骨架，
 * 子类只需提供 preCheck（充足性校验）与方向推导。对标 member.account 的各 Action 处理器。
 */
public abstract class AbstractInventoryProcessor implements InventoryProcessor {

    @Autowired
    protected InventoryService inventoryService;
    @Autowired
    protected StockRecordService stockRecordService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        preCheck(context);

        InventoryService.QtyDTO qty = inventoryService.applyQty(context.getInventory().getId(),
                InventoryService.ApplyQtyParam.builder()
                        .action(InventoryService.ApplyQtyParam.Action.valueOf(context.getAction().name()))
                        .qty(context.getQty())
                        .build());

        stockRecordService.record(StockRecordService.RecordReq.builder()
                .warehouseId(context.getInventory().getWarehouseId())
                .warehouseName(context.getInventory().getWarehouseName())
                .skuId(context.getInventory().getSkuId())
                .skuCode(context.getInventory().getSkuCode())
                .skuName(context.getInventory().getSkuName())
                .transNo(context.getTransNo())
                .bizType(context.getBizType())
                .bizNo(context.getBizNo())
                .direction(directionOf(qty))
                .changeQty(context.getQty())
                .availableBefore(qty.getOldValue().getAvailable())
                .availableAfter(qty.getNewValue().getAvailable())
                .lockedBefore(qty.getOldValue().getLocked())
                .lockedAfter(qty.getNewValue().getLocked())
                .summary(context.getSummary())
                .remark(context.getRemark())
                .operator(context.getOperator())
                .build());

        return ProcessResult.success(context.getTransNo(), context.getInventory().getId(), qty);
    }

    /** 充足性校验（行锁已加，读到的数量为权威值）；无前置校验的子类可不重写 */
    protected void preCheck(ProcessContext context) {
    }

    /** 流水方向：IN 实物入 / OUT 实物出 / NONE 状态变更（总量不变） */
    protected abstract String directionOf(InventoryService.QtyDTO qty);

    /** 由总量前后值推导方向 */
    protected String directionByTotal(BigDecimal before, BigDecimal after) {
        int cmp = after.compareTo(before);
        return cmp > 0 ? "IN" : cmp < 0 ? "OUT" : "NONE";
    }
}
