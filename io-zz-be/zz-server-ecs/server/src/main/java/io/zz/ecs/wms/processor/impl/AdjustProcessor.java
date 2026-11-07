package io.zz.ecs.wms.processor.impl;

import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import org.springframework.stereotype.Component;

/**
 * 盘点调整：可用 +、总量 +（qty 可正可负），按总量净变动记 IN/OUT/NONE。
 */
@Component("adjustProcessor")
public class AdjustProcessor extends AbstractInventoryProcessor {
    @Override
    protected String directionOf(InventoryService.QtyDTO qty) {
        return directionByTotal(qty.getOldValue().getTotal(), qty.getNewValue().getTotal());
    }
}
