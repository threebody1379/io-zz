package io.zz.wms.core.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.processor.StockProcessorSupport;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** 销售出库：只扣 locked 与 total，记 OUT 流水；available 与冻结单不动。 */
@Component
public class OrderShipProcessor extends AbstractStockProcessor {

    public OrderShipProcessor(StockProcessorSupport support) {
        super(support);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        support.checkLpnVersion(before, param.getVersion());
        BigDecimal qty = support.positive(param.getQty(), "出库数量");
        Zssert.check(qty.compareTo(support.nvl(before.getLockedQty())) <= 0,
                ResultCode.INVALID_PARAMS, "销售出库只能扣减锁定数量，请先占用库存");
        support.checkOrderSource(param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), false);

        StockProcessor.ChangeDTO result = support.applyChange(context, before,
                BigDecimal.ZERO, qty.negate(), BigDecimal.ZERO, qty.negate(),
                before.getLocationId(), before.getLocationCode(),
                StockBizType.ORDER_SHIP, Direction.OUT, qty,
                null, null,
                param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), param.getReason(), param.getRemark(), null, null);
        return ProcessResult.success(result);
    }

    @Data
    public static class Param {
        Integer version;
        BigDecimal qty;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }
}
