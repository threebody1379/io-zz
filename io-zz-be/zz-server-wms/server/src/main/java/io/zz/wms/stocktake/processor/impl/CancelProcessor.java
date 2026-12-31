package io.zz.wms.stocktake.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.StockCheckStatus;
import io.zz.wms.stocktake.processor.StockCheckFlowSupport;
import io.zz.wms.stocktake.processor.StockCheckProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/** 取消：CREATED / COUNTING / RECOUNTING → CANCELLED，已确认调账的盘点单不允许取消。 */
@Component
@RequiredArgsConstructor
public class CancelProcessor implements StockCheckProcessor {

    private static final Set<StockCheckStatus> CANCELLABLE = Set.of(
            StockCheckStatus.CREATED, StockCheckStatus.COUNTING, StockCheckStatus.RECOUNTING);

    private final StockCheckFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireCheck();
        Zssert.check(CANCELLABLE.contains(before.getStatus()), ResultCode.INVALID_PARAMS,
                "当前状态[{}]不允许取消盘点", before.getStatus());

        int version = flow.versionOf(before, param.getVersion());
        var after = flow.updateCheck(before, version, operator,
                u -> u.set(StockCheck::getStatus, StockCheckStatus.CANCELLED));
        return ProcessResult.success(ActionDTO.builder()
                .check(after).diffs(List.of()).changes(List.of()).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
