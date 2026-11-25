package io.zz.wms.stocktake.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockRecordService;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.CheckType;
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
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 差异确认：逐行按「最终实盘 - 当前账面」生成 ADJUST 流水，盘点单推进到 CONFIRMED。
 * <p>
 * 账面数量在确认时实时查 LPN（不取开账快照）；有差异的行必须绑定 LPN，
 * 动态盘点存在差异时必须先复盘再确认。调账与单据状态推进同事务，任一失败整体回滚。
 */
@Component
@RequiredArgsConstructor
public class ConfirmProcessor implements StockCheckProcessor {

    private final StockCheckFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireCheck();
        Zssert.check(before.getStatus() == StockCheckStatus.COUNTING
                        || before.getStatus() == StockCheckStatus.RECOUNTING,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许确认差异", before.getStatus());

        int version = flow.versionOf(before, param.getVersion());
        List<StockCheckItem> items = flow.itemsOfCheck(before.getId());
        Zssert.check(!items.isEmpty(), ResultCode.INVALID_PARAMS, "盘点明细为空，无法确认差异");
        Map<Long, ConfirmRow> rows = param.getItems() == null ? Map.of() : param.getItems().stream()
                .collect(Collectors.toMap(ConfirmRow::getItemId, e -> e, (a, b) -> b));

        List<ItemDiffDTO> diffs = new ArrayList<>();
        for (StockCheckItem item : items) {
            // 未绑定 LPN 的手工行无法得到账面真值，也不走 ADJUST，仅返回展示用空差异
            Lpn lpn = item.getLpnId() == null ? null : flow.requireLpn(item, before.getWarehouseId());
            diffs.add(StockCheckFlowSupport.diff(before, item, lpn));
        }
        boolean hasDiff = diffs.stream().anyMatch(e -> e.getDiffQty() != null
                && e.getDiffQty().signum() != 0);
        if (hasDiff && before.getCheckType() == CheckType.DYNAMIC) {
            Zssert.check(before.getStatus() == StockCheckStatus.RECOUNTING
                            && Boolean.TRUE.equals(before.getRecheckFlag()),
                    ResultCode.INVALID_PARAMS, "动态盘点存在差异，必须先复盘再确认");
        }

        List<StockRecordService.StockRecordDTO> changes = new ArrayList<>();
        for (ItemDiffDTO diff : diffs) {
            if (diff.getDiffQty() == null || diff.getDiffQty().signum() == 0) {
                continue;
            }
            ConfirmRow row = rows.get(diff.getItemId());
            Integer lpnVersion = row == null ? diff.getLpnVersion()
                    : Optional.ofNullable(row.getLpnVersion()).orElse(diff.getLpnVersion());
            StockProcessor.ChangeDTO change = flow.adjust(before, diff, lpnVersion,
                    param.getReason(), param.getRemark(), operator);
            if (change.getStockRecord() != null) {
                changes.add(change.getStockRecord());
            }
        }

        var after = flow.updateCheck(before, version, operator,
                u -> u.set(StockCheck::getStatus, StockCheckStatus.CONFIRMED));
        return ProcessResult.success(ActionDTO.builder()
                .check(after).diffs(diffs).changes(changes).build());
    }

    @Data
    public static class Param {
        Integer version;
        /** 可选：按明细指定 LPN 期望版本；不传则使用确认时读到的版本 */
        List<ConfirmRow> items;
        String reason;
        String remark;
    }

    @Data
    public static class ConfirmRow {
        Long itemId;
        Integer lpnVersion;
    }
}
