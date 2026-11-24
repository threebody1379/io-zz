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

/** 订单释放：locked → available，total 不变，记 NONE 流水。 */
@Component
public class OrderReleaseProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        checkLpnVersion(before, param.getVersion());
        BigDecimal qty = positive(param.getQty(), "释放数量");
        Zssert.check(qty.compareTo(nvl(before.getLockedQty())) <= 0,
                ResultCode.INVALID_PARAMS, "释放数量超过 LPN 锁定数量");
        checkOrderSource(param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), true);

        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(qty, qty.negate(), ZERO, ZERO))
                .locationId(before.getLocationId()).locationCode(before.getLocationCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.ORDER_RELEASE).direction(Direction.NONE).changeQty(qty)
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
