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

/** 订单释放：locked → available，total 不变，记 NONE 流水。 */
@Component
public class OrderReleaseProcessor extends AbstractStockProcessor {

    public OrderReleaseProcessor(StockProcessorSupport support) {
        super(support);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        support.checkLpnVersion(before, param.getVersion());
        BigDecimal qty = support.positive(param.getQty(), "释放数量");
        Zssert.check(qty.compareTo(support.nvl(before.getLockedQty())) <= 0,
                ResultCode.INVALID_PARAMS, "释放数量超过 LPN 锁定数量");
        support.checkOrderSource(param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), true);

        StockProcessor.ChangeDTO result = support.applyChange(context, before,
                qty, qty.negate(), BigDecimal.ZERO, BigDecimal.ZERO,
                before.getLocationId(), before.getLocationCode(),
                StockBizType.ORDER_RELEASE, Direction.NONE, qty,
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
