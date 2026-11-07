package io.zz.ecs.wms.processor.impl;

import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import org.springframework.stereotype.Component;

/**
 * 退货入库：可用 +、总量 +，记 IN 流水（与采购入库同效）。
 */
@Component("returnInProcessor")
public class ReturnInProcessor extends AbstractInventoryProcessor {
    @Override
    protected String directionOf(InventoryService.QtyDTO qty) {
        return directionByTotal(qty.getOldValue().getTotal(), qty.getNewValue().getTotal());
    }
}
