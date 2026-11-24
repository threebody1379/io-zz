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
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 冻结：先建冻结单，再 CAS 扣 available 加 frozen，最后写 FREEZE 流水，三步同事务。
 * 已冻结部分已从 available 扣除，新增量不超过当前 available 即满足冻结上界。
 */
@Component
public class FreezeProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        checkLpnVersion(before, param.getVersion());
        BigDecimal qty = positive(param.getFreezeQty(), "冻结数量");
        Zssert.checkNonNull(before.getLocationId(), ResultCode.INVALID_PARAMS,
                "未上架 / 在途 LPN 不支持冻结");
        Zssert.check(qty.compareTo(nvl(before.getAvailableQty())) <= 0,
                ResultCode.INVALID_PARAMS, "冻结数量超过 LPN 可用数量");

        StockFreeze freeze = StockFreeze.builder()
                .code(seqnoClient.next(StockFreeze.SEQNO_SCENE))
                .lpnId(before.getId())
                .lpnCode(before.getCode())
                .warehouseId(before.getWarehouseId())
                .warehouseName(before.getWarehouseName())
                .locationId(before.getLocationId())
                .locationCode(before.getLocationCode())
                .skuId(before.getSkuId())
                .skuCode(before.getSkuCode())
                .skuName(before.getSkuName())
                .batchNo(before.getBatchNo())
                .expiryDate(before.getExpiryDate())
                .freezeQty(qty)
                .releasedQty(BigDecimal.ZERO)
                .status(FreezeStatus.FREEZING)
                .reason(param.getReason())
                .relatedOrderNo(param.getRelatedOrderNo())
                .remark(param.getRemark())
                .version(0)
                .creator(context.getOperator().getOperatorName())
                .creatorId(context.getOperator().getOperatorId())
                .modifier(context.getOperator().getOperatorName())
                .modifierId(context.getOperator().getOperatorId())
                .build();
        stockFreezeMapper.insert(freeze);

        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(qty.negate(), ZERO, qty, ZERO))
                .locationId(before.getLocationId()).locationCode(before.getLocationCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.FREEZE).direction(Direction.NONE).changeQty(qty)
                        .sourceType(param.getSourceType()).sourceId(param.getSourceId()).sourceItemId(param.getSourceItemId())
                        .relatedOrderNo(param.getRelatedOrderNo()).reason(param.getReason()).remark(param.getRemark())
                        .freezeId(freeze.getId()).freezeNo(freeze.getCode())
                        .build())
                .build());
        publishFreeze(freeze, null, context.getOperator());
        return ProcessResult.success(result.toBuilder().freeze(fromFreeze(freeze)).build());
    }

    @Data
    public static class Param {
        Integer version;
        BigDecimal freezeQty;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String reason;
        String relatedOrderNo;
        String remark;
    }
}
