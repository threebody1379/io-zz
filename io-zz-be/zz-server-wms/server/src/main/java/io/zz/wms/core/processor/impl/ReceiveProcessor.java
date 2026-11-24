package io.zz.wms.core.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.LpnSnapshot;
import io.zz.wms.core.domain.StockRecord.QuantitySnapshot;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.domain.StockRecord.WarehouseSnapshot;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockRecordService;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** 首次收货：建 LPN（可在途）+ 写实物入库流水，数量从 0 起。 */
@Component
public class ReceiveProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Zssert.checkNonNull(param.getWarehouseId(), ResultCode.INVALID_PARAMS, "仓库不能为空");
        Zssert.checkNonNull(param.getSkuId(), ResultCode.INVALID_PARAMS, "SKU 不能为空");
        BigDecimal qty = positive(param.getQty(), "入库数量");
        Warehouse warehouse = requireWarehouse(param.getWarehouseId());
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        Location location = checkTargetLocation(param.getLocationId(), param.getWarehouseId(), false);

        String code = StringUtils.isBlank(param.getCode())
                ? nextLpnCode() : param.getCode().trim();
        checkLpnCodeUnique(param.getWarehouseId(), code);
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
        StockProcessor.ChangeDTO result = createLpnAndRecord(lpn, qty, RecordReq.builder()
                .bizType(bizType).direction(Direction.IN).changeQty(qty)
                .sourceType(param.getSourceType()).sourceId(param.getSourceId()).sourceItemId(param.getSourceItemId())
                .relatedOrderNo(param.getRelatedOrderNo()).reason(param.getReason()).remark(param.getRemark())
                .operator(context.getOperator())
                .build());
        return ProcessResult.success(result);
    }

    private Warehouse requireWarehouse(Long id) {
        Warehouse warehouse = warehouseMapper.selectById(id);
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        return warehouse;
    }

    private String nextLpnCode() {
        return seqnoClient.next(Lpn.SEQNO_SCENE);
    }

    private void checkLpnCodeUnique(Long warehouseId, String code) {
        Zssert.check(lpnMapper.selectCount(Wrappers.<Lpn>lambdaQuery()
                        .eq(Lpn::getWarehouseId, warehouseId)
                        .eq(Lpn::getCode, code)) == 0,
                ResultCode.INVALID_PARAMS, "仓库内 LPN 号[{}]已存在", code);
    }

    /** 首次收货：建 LPN 后写流水，数量快照从 0 起。 */
    private StockProcessor.ChangeDTO createLpnAndRecord(Lpn lpn, BigDecimal qty, RecordReq req) {
        WarehouseSnapshot whBefore = warehouseSnapshot(lpn.getWarehouseId());
        try {
            lpnMapper.insert(lpn);
        } catch (DuplicateKeyException e) {
            throw ResultCode.INVALID_PARAMS.toException("仓库内 LPN 号[{}]已存在", lpn.getCode());
        }
        LpnSnapshot snapshot = LpnSnapshot.builder()
                .availableBefore(ZERO).availableAfter(qty)
                .lockedBefore(ZERO).lockedAfter(ZERO)
                .frozenBefore(ZERO).frozenAfter(ZERO)
                .totalBefore(ZERO).totalAfter(qty)
                .build();
        StockRecordService.StockRecordDTO record = appendRecord(lpn, req.toBuilder()
                .snapshot(QuantitySnapshot.builder().wh(shift(whBefore, qty, ZERO, ZERO)).lpn(snapshot).build())
                .build());
        publishLpn(null, lpn, req.getOperator());
        return StockProcessor.ChangeDTO.builder()
                .lpn(beanConverter.fromLpn(lpn))
                .stockRecord(record)
                .build();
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
