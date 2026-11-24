package io.zz.wms.core.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.domain.StockFreeze.FreezeStatus;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.processor.StockProcessorSupport;
import io.zz.wms.core.service.StockFreezeService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** 解冻：本单未释放额度内 frozen → available，支持部分解冻，冻结单 CAS 与 LPN CAS 同事务。 */
@Component
public class UnfreezeProcessor extends AbstractStockProcessor {

    public UnfreezeProcessor(StockProcessorSupport support) {
        super(support);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        StockFreeze freeze = support.requireFreeze(param.getFreezeId());
        BigDecimal qty = support.positive(param.getQty(), "解冻数量");
        int expected = support.versionOf(freeze, param.getVersion());
        BigDecimal remaining = support.nvl(freeze.getFreezeQty()).subtract(support.nvl(freeze.getReleasedQty()));
        Zssert.check(qty.compareTo(remaining) <= 0, ResultCode.INVALID_PARAMS, "解冻数量超过冻结单剩余额度");

        BigDecimal released = support.nvl(freeze.getReleasedQty()).add(qty);
        FreezeStatus status = released.compareTo(freeze.getFreezeQty()) >= 0
                ? FreezeStatus.RELEASED : FreezeStatus.PARTIAL_RELEASED;
        int updated = support.updateFreeze(freeze, expected, released, status, context.getOperator());
        Zssert.check(updated == 1, ResultCode.INVALID_PARAMS, "冻结单已被他人修改，请刷新后重试");

        Lpn before = support.requireLpn(freeze.getLpnId());
        String reason = param.getReason() == null ? freeze.getReason() : param.getReason();
        StockProcessor.ChangeDTO result = support.applyChange(context, before,
                qty, BigDecimal.ZERO, qty.negate(), BigDecimal.ZERO,
                before.getLocationId(), before.getLocationCode(),
                StockBizType.UNFREEZE, Direction.NONE, qty,
                null, null,
                param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                freeze.getRelatedOrderNo(), reason, param.getRemark(),
                freeze.getId(), freeze.getCode());

        StockFreezeService.StockFreezeDTO after = support.fromFreeze(support.reloadFreeze(freeze.getId()));
        support.publishFreeze(freeze, after, context.getOperator());
        return ProcessResult.success(result.toBuilder().freeze(after).build());
    }

    @Data
    public static class Param {
        Long freezeId;
        BigDecimal qty;
        /** 冻结单期望版本 */
        Integer version;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String reason;
        String remark;
    }
}
