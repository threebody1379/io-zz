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

/** 订单占用：available → locked，total 不变，记 NONE 流水。 */
@Component
public class OrderReserveProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        checkLpnVersion(before, param.getVersion());
        BigDecimal qty = positive(param.getQty(), "占用数量");
        Zssert.check(qty.compareTo(nvl(before.getAvailableQty())) <= 0,
                ResultCode.INVALID_PARAMS, "占用数量超过 LPN 可用数量");
        checkOrderSource(param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), true);

        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(qty.negate(), qty, ZERO, ZERO))
                .locationId(before.getLocationId()).locationCode(before.getLocationCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.ORDER_RESERVE).direction(Direction.NONE).changeQty(qty)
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
