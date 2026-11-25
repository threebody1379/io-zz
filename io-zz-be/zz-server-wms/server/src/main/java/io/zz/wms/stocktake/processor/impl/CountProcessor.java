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
 * 录入实盘：CREATED / COUNTING → RECOUNTING，只回写明细作业数量，不改库存。
 * <p>
 * 账面对比由实时差异接口按 LPN 计算；重复录入会覆盖该行前一次实盘值（按行版本 CAS）。
 */
@Component
@RequiredArgsConstructor
public class CountProcessor implements StockCheckProcessor {

    private final StockCheckFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireCheck();
        Zssert.check(before.getStatus() == StockCheckStatus.CREATED
                        || before.getStatus() == StockCheckStatus.COUNTING,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许录入实盘", before.getStatus());

        int version = flow.versionOf(before, param.getVersion());
        List<StockCheckFlowSupport.QtyRow> rows = param.getItems() == null ? List.of() : param.getItems();
        var items = flow.updateQty(before, rows, false, operator);
        var after = flow.updateCheck(before, version, operator, u -> {
            u.set(StockCheck::getStatus, StockCheckStatus.RECOUNTING);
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
