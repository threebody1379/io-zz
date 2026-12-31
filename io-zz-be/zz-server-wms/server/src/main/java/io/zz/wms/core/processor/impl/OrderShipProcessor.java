package io.zz.wms.core.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** 销售出库：只扣 locked 与 total，记 OUT 流水；available 与冻结单不动。 */
@Component
public class OrderShipProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        checkLpnVersion(before, param.getVersion());
        BigDecimal qty = positive(param.getQty(), "出库数量");
        Zssert.check(qty.compareTo(nvl(before.getLockedQty())) <= 0,
                ResultCode.INVALID_PARAMS, "销售出库只能扣减锁定数量，请先占用库存");
        checkOrderSource(param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), false);

        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(ZERO, qty.negate(), ZERO, qty.negate()))
                .locationId(before.getLocationId()).locationCode(before.getLocationCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.ORDER_SHIP).direction(Direction.OUT).changeQty(qty)
                        .sourceType(param.getSourceType()).sourceId(param.getSourceId()).sourceItemId(param.getSourceItemId())
                        .relatedOrderNo(param.getRelatedOrderNo()).reason(param.getReason()).remark(param.getRemark())
                        .build())
                .build());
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
