package io.zz.ecs.wms.processor.impl;

import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 取消释放：校验锁定充足，锁定 -、可用 +，记 NONE 流水（总量不变）。
 */
@Component("orderReleaseProcessor")
public class OrderReleaseProcessor extends AbstractInventoryProcessor {
    @Override
    protected void preCheck(ProcessContext context) {
        BigDecimal locked = Optional.ofNullable(context.getInventory().getLockedQty()).orElse(BigDecimal.ZERO);
        Zssert.isTrue(locked.compareTo(context.getQty()) >= 0, ResultCode.INVALID_PARAMS, "锁定库存不足（可能已发货或未占用）");
    }

    @Override
    protected String directionOf(InventoryService.QtyDTO qty) {
        return directionByTotal(qty.getOldValue().getTotal(), qty.getNewValue().getTotal());
    }
}
