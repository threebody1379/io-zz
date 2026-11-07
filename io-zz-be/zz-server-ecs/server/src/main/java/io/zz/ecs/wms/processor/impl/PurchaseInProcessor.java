package io.zz.ecs.wms.processor.impl;

import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import org.springframework.stereotype.Component;

/**
 * 采购入库：可用 +、总量 +，记 IN 流水。
 */
@Component("purchaseInProcessor")
public class PurchaseInProcessor extends AbstractInventoryProcessor {
    @Override
    protected String directionOf(InventoryService.QtyDTO qty) {
        return directionByTotal(qty.getOldValue().getTotal(), qty.getNewValue().getTotal());
    }
}
