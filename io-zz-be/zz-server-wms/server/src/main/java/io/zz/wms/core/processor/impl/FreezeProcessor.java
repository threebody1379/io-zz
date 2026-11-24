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
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 冻结：先建冻结单，再 CAS 扣 available 加 frozen，最后写 FREEZE 流水，三步同事务。
 * 已冻结部分已从 available 扣除，新增量不超过当前 available 即满足冻结上界。
 */
@Component
public class FreezeProcessor extends AbstractStockProcessor {

    public FreezeProcessor(StockProcessorSupport support) {
        super(support);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        support.checkLpnVersion(before, param.getVersion());
        BigDecimal qty = support.positive(param.getFreezeQty(), "冻结数量");
        Zssert.checkNonNull(before.getLocationId(), ResultCode.INVALID_PARAMS,
                "未上架 / 在途 LPN 不支持冻结");
        Zssert.check(qty.compareTo(support.nvl(before.getAvailableQty())) <= 0,
                ResultCode.INVALID_PARAMS, "冻结数量超过 LPN 可用数量");

        StockFreeze freeze = StockFreeze.builder()
                .code(support.nextFreezeCode())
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
        support.saveFreeze(freeze);

        StockProcessor.ChangeDTO result = support.applyChange(context, before,
                qty.negate(), BigDecimal.ZERO, qty, BigDecimal.ZERO,
                before.getLocationId(), before.getLocationCode(),
                StockBizType.FREEZE, Direction.NONE, qty,
                null, null,
                param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), param.getReason(), param.getRemark(),
                freeze.getId(), freeze.getCode());
        support.publishFreeze(freeze, null, context.getOperator());
        return ProcessResult.success(result.toBuilder().freeze(support.fromFreeze(freeze)).build());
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
