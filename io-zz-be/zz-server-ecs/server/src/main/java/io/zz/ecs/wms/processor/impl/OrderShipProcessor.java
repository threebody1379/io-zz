package io.zz.ecs.wms.processor.impl;

import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 发货出库：校验锁定充足，锁定 -、总量 -，记 OUT 流水。
 */
@Component("orderShipProcessor")
public class OrderShipProcessor extends AbstractInventoryProcessor {
    @Override
    protected void preCheck(ProcessContext context) {
        BigDecimal locked = Optional.ofNullable(context.getInventory().getLockedQty()).orElse(BigDecimal.ZERO);
        Zssert.isTrue(locked.compareTo(context.getQty()) >= 0, ResultCode.INVALID_PARAMS, "锁定库存不足（可能未占用或已发货）");
    }

    @Override
    protected String directionOf(InventoryService.QtyDTO qty) {
        return directionByTotal(qty.getOldValue().getTotal(), qty.getNewValue().getTotal());
    }
}
