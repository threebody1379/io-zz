package io.zz.wms.core.processor.impl;

import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.processor.StockProcessorSupport;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** 首次收货：建 LPN（可在途）+ 写实物入库流水，数量从 0 起。 */
@Component
public class ReceiveProcessor extends AbstractStockProcessor {

    public ReceiveProcessor(StockProcessorSupport support) {
        super(support);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Zssert.checkNonNull(param.getWarehouseId(), ResultCode.INVALID_PARAMS, "仓库不能为空");
        Zssert.checkNonNull(param.getSkuId(), ResultCode.INVALID_PARAMS, "SKU 不能为空");
        BigDecimal qty = support.positive(param.getQty(), "入库数量");
        Warehouse warehouse = support.requireWarehouse(param.getWarehouseId());
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        Location location = support.checkTargetLocation(param.getLocationId(), param.getWarehouseId(), false);

        String code = StringUtils.isBlank(param.getCode())
                ? support.nextLpnCode() : param.getCode().trim();
        support.checkLpnCodeUnique(param.getWarehouseId(), code);
        StockBizType bizType = Optional.ofNullable(param.getBizType()).orElse(StockBizType.PURCHASE_IN);
        Zssert.check(bizType == StockBizType.PURCHASE_IN || bizType == StockBizType.RETURN_IN,
                ResultCode.INVALID_PARAMS, "首次收货只支持 PURCHASE_IN / RETURN_IN");

        Lpn lpn = Lpn.builder()
                .code(code)
                .lpnType(Optional.ofNullable(param.getLpnType()).orElse(Lpn.LpnType.PALLET))
                .warehouseId(param.getWarehouseId())
                .warehouseName(warehouse.getName())
                .locationId(location == null ? null : location.getId())
                .locationCode(location == null ? "" : location.getCode())
                .skuId(param.getSkuId())
                .skuCode(param.getSkuCode())
                .skuName(param.getSkuName())
                .batchNo(param.getBatchNo())
                .productionDate(param.getProductionDate())
                .expiryDate(param.getExpiryDate())
                .unitWeight(param.getUnitWeight())
                .unitVolume(param.getUnitVolume())
                .availableQty(qty)
                .lockedQty(BigDecimal.ZERO)
                .frozenQty(BigDecimal.ZERO)
                .totalQty(qty)
                .remark(param.getRemark())
                .version(0)
                .creator(context.getOperator().getOperatorName())
                .creatorId(context.getOperator().getOperatorId())
                .modifier(context.getOperator().getOperatorName())
                .modifierId(context.getOperator().getOperatorId())
                .build();
        StockProcessor.ChangeDTO result = support.createLpnAndRecord(lpn, bizType, qty,
                param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), param.getReason(), param.getRemark(), context.getOperator());
        return ProcessResult.success(result);
    }

    @Data
    public static class Param {
        String code;
        Lpn.LpnType lpnType;
        Long warehouseId;
        Long locationId;
        Long skuId;
        String skuCode;
        String skuName;
        String batchNo;
        LocalDate productionDate;
        LocalDate expiryDate;
        BigDecimal unitWeight;
        BigDecimal unitVolume;
        BigDecimal qty;
        StockBizType bizType;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }
}
