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

/**
 * 复盘：COUNTING / RECOUNTING → RECOUNTING，写入 recheckQty 并置复盘标记。
 * <p>
 * 动态盘点存在差异时，确认前必须完成复盘；复盘值优先于实盘值作为最终实盘口径。
 */
@Component
@RequiredArgsConstructor
public class RecountProcessor implements StockCheckProcessor {

    private final StockCheckFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireCheck();
        Zssert.check(before.getStatus() == StockCheckStatus.COUNTING
                        || before.getStatus() == StockCheckStatus.RECOUNTING,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许复盘", before.getStatus());

        int version = flow.versionOf(before, param.getVersion());
        List<StockCheckFlowSupport.QtyRow> rows = param.getItems() == null ? List.of() : param.getItems();
        var items = flow.updateQty(before, rows, true, operator);
        var after = flow.updateCheck(before, version, operator, u -> {
            u.set(StockCheck::getStatus, StockCheckStatus.RECOUNTING);
            u.set(StockCheck::getRecheckFlag, true);
            if (param.getRemark() != null) {
                u.set(StockCheck::getRemark, param.getRemark());
            }
        });
        return ProcessResult.success(ActionDTO.builder()
                .check(after).diffs(flow.diffs(after, items)).changes(List.of()).build());
    }

    @Data
    public static class Param {
        Integer version;
        List<StockCheckFlowSupport.QtyRow> items;
        String remark;
    }
}
