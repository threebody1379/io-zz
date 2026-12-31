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

/** 盘点调整：按正负差异改 available 与 total，盘盈记 IN、盘亏记 OUT。 */
@Component
public class AdjustProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        checkLpnVersion(before, param.getVersion());
        BigDecimal delta = param.getDeltaQty();
        Zssert.checkNonNull(delta, ResultCode.INVALID_PARAMS, "调整数量不能为空");
        Zssert.check(delta.compareTo(BigDecimal.ZERO) != 0, ResultCode.INVALID_PARAMS, "调整数量不能为 0");
        Zssert.check(nvl(before.getAvailableQty()).add(delta).compareTo(BigDecimal.ZERO) >= 0
                        && nvl(before.getTotalQty()).add(delta).compareTo(BigDecimal.ZERO) >= 0,
                ResultCode.INVALID_PARAMS, "调整后数量不能为负");

        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(delta, ZERO, ZERO, delta))
                .locationId(before.getLocationId()).locationCode(before.getLocationCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.ADJUST)
                        .direction(delta.signum() > 0 ? Direction.IN : Direction.OUT).changeQty(delta.abs())
                        .sourceType(param.getSourceType()).sourceId(param.getSourceId()).sourceItemId(param.getSourceItemId())
                        .relatedOrderNo(param.getRelatedOrderNo()).reason(param.getReason()).remark(param.getRemark())
                        .build())
                .build());
        return ProcessResult.success(result);
    }

    @Data
    public static class Param {
        Integer version;
        BigDecimal deltaQty;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }
}
