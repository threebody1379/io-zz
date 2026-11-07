package io.zz.ecs.wms.processor.impl;

import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 下单占用：校验可用充足，可用 -、锁定 +，记 NONE 流水（总量不变）。
 */
@Component("orderReserveProcessor")
public class OrderReserveProcessor extends AbstractInventoryProcessor {
    @Override
    protected void preCheck(ProcessContext context) {
        BigDecimal avail = Optional.ofNullable(context.getInventory().getAvailableQty()).orElse(BigDecimal.ZERO);
        Zssert.isTrue(avail.compareTo(context.getQty()) >= 0, ResultCode.INVALID_PARAMS, "可用库存不足");
    }

    @Override
    protected String directionOf(InventoryService.QtyDTO qty) {
        return directionByTotal(qty.getOldValue().getTotal(), qty.getNewValue().getTotal());
    }
}
