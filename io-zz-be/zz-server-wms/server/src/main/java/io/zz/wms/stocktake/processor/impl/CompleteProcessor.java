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

/** 完成：CONFIRMED → COMPLETED，库存调整已在确认动作中完成，本动作只关单。 */
@Component
@RequiredArgsConstructor
public class CompleteProcessor implements StockCheckProcessor {

    private final StockCheckFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireCheck();
        Zssert.check(before.getStatus() == StockCheckStatus.CONFIRMED, ResultCode.INVALID_PARAMS,
                "仅 CONFIRMED 状态可完成盘点，当前状态[{}]", before.getStatus());

        int version = flow.versionOf(before, param.getVersion());
        var after = flow.updateCheck(before, version, operator,
                u -> u.set(StockCheck::getStatus, StockCheckStatus.COMPLETED));
        return ProcessResult.success(ActionDTO.builder()
                .check(after).diffs(List.of()).changes(List.of()).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
