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

/** 盘点调整：按正负差异改 available 与 total，盘盈记 IN、盘亏记 OUT。 */
@Component
public class AdjustProcessor extends AbstractStockProcessor {

    public AdjustProcessor(StockProcessorSupport support) {
        super(support);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        support.checkLpnVersion(before, param.getVersion());
        BigDecimal delta = param.getDeltaQty();
        Zssert.checkNonNull(delta, ResultCode.INVALID_PARAMS, "调整数量不能为空");
        Zssert.check(delta.compareTo(BigDecimal.ZERO) != 0, ResultCode.INVALID_PARAMS, "调整数量不能为 0");
        Zssert.check(support.nvl(before.getAvailableQty()).add(delta).compareTo(BigDecimal.ZERO) >= 0
                        && support.nvl(before.getTotalQty()).add(delta).compareTo(BigDecimal.ZERO) >= 0,
                ResultCode.INVALID_PARAMS, "调整后数量不能为负");

        StockProcessor.ChangeDTO result = support.applyChange(context, before,
                delta, BigDecimal.ZERO, BigDecimal.ZERO, delta,
                before.getLocationId(), before.getLocationCode(),
                StockBizType.ADJUST, delta.signum() > 0 ? Direction.IN : Direction.OUT, delta.abs(),
                null, null,
                param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), param.getReason(), param.getRemark(), null, null);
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
