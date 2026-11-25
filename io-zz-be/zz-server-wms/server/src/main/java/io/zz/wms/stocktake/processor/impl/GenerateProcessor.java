package io.zz.wms.stocktake.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.StockCheckStatus;
import io.zz.wms.stocktake.domain.StockCheckItem;
import io.zz.wms.stocktake.processor.StockCheckFlowSupport;
import io.zz.wms.stocktake.processor.StockCheckProcessor;
import io.zz.wms.stocktake.service.StockCheckService.ItemDiffDTO;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 生成盘点明细：按盘点范围从 LPN 开账，一行一个 LPN，实盘 / 复盘数量留空。
 * <p>
 * 账面数量仍为实时派生值，不在本表落快照；静态盘点必须先暂停范围内库存变动，
 * 当前版本未接入盘点锁，因此明确拒绝，避免生成不可信的静态账。
 */
@Component
@RequiredArgsConstructor
public class GenerateProcessor implements StockCheckProcessor {

    private final StockCheckFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireCheck();
        Zssert.check(before.getStatus() == StockCheckStatus.CREATED, ResultCode.INVALID_PARAMS,
                "仅 CREATED 状态可生成盘点明细，当前状态[{}]", before.getStatus());
        Zssert.check(before.getCheckType() != StockCheck.CheckType.STATIC, ResultCode.INVALID_PARAMS,
                "静态盘点需先对盘点范围加盘点锁，当前版本暂未开放");
        Zssert.check(flow.itemsOfCheck(before.getId()).isEmpty(), ResultCode.INVALID_PARAMS,
                "盘点明细已生成，不能重复生成");

        int version = flow.versionOf(before, param.getVersion());
        List<Lpn> lpns = flow.lpnsInScope(before);
        List<StockCheckItem> items = new ArrayList<>();
        for (int i = 0; i < lpns.size(); i++) {
            Lpn lpn = lpns.get(i);
            items.add(StockCheckItem.builder()
                    .lineNo(i + 1)
                    .locationId(lpn.getLocationId())
                    .locationCode(lpn.getLocationCode() == null ? "" : lpn.getLocationCode())
                    .lpnId(lpn.getId())
                    .lpnCode(lpn.getCode())
                    .skuId(lpn.getSkuId())
                    .skuCode(lpn.getSkuCode())
                    .skuName(lpn.getSkuName())
                    .remark(param.getRemark())
                    .build());
        }
        flow.insertItems(before, items, operator);
        var after = flow.updateCheck(before, version, operator, u -> {
            u.set(StockCheck::getStatus, StockCheckStatus.COUNTING);
            if (param.getRemark() != null) {
                u.set(StockCheck::getRemark, param.getRemark());
            }
        });

        Map<Long, Lpn> lpnById = lpns.stream().collect(Collectors.toMap(Lpn::getId, e -> e));
        List<ItemDiffDTO> diffs = items.stream()
                .map(item -> StockCheckFlowSupport.diff(after, item, lpnById.get(item.getLpnId())))
                .toList();
        return ProcessResult.success(ActionDTO.builder()
                .check(after).diffs(diffs).changes(List.of()).build());
    }

    @Data
    public static class Param {
        Integer version;
        String remark;
    }
}
