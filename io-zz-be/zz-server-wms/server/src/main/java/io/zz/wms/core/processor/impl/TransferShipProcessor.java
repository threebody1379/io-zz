package io.zz.wms.core.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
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
import java.util.Objects;
import java.util.Optional;

/**
 * 调拨发运：调出仓扣减可用库存并写 OUT 流水，同时在调入仓生成在途 LPN（location_id = null）并写 IN 流水。
 * <p>
 * 两端在同一事务内完成，是跨仓货权转移的唯一库存入口；不生成 inbound / outbound 单据。
 * 调入仓 LPN 上架仍走 {@link StockProcessor.Action#PUTAWAY}。
 */
@Component
public class TransferShipProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn source = context.requireLpn();
        checkLpnVersion(source, param.getVersion());

        BigDecimal qty = positive(param.getQty(), "调拨数量");
        Zssert.check(qty.compareTo(nvl(source.getAvailableQty())) <= 0,
                ResultCode.INVALID_PARAMS, "调拨数量不能超过 LPN 可用数量");
        Zssert.checkNonNull(param.getFromWarehouseId(), ResultCode.INVALID_PARAMS, "调出仓不能为空");
        Zssert.check(Objects.equals(source.getWarehouseId(), param.getFromWarehouseId()),
                ResultCode.INVALID_PARAMS, "LPN 不属于调出仓");
        Zssert.checkNonNull(param.getToWarehouseId(), ResultCode.INVALID_PARAMS, "调入仓不能为空");
        Zssert.check(!Objects.equals(param.getFromWarehouseId(), param.getToWarehouseId()),
                ResultCode.INVALID_PARAMS, "调出仓与调入仓不能相同");
        if (param.getSourceType() != null) {
            Zssert.check(param.getSourceType() == SourceType.TRANSFER,
                    ResultCode.INVALID_PARAMS, "调拨流水的来源类型必须为 TRANSFER");
        }
        Zssert.checkNonNull(param.getSourceId(), ResultCode.INVALID_PARAMS, "来源调拨单 id 不能为空");
        Zssert.checkNonNull(param.getSourceItemId(), ResultCode.INVALID_PARAMS, "来源调拨明细 id 不能为空");
        Zssert.checkStringNotEmpty(param.getRelatedOrderNo(), ResultCode.INVALID_PARAMS, "关联调拨单号不能为空");

        StockProcessor.ChangeDTO sourceChange = applyChange(context, source, ChangeReq.builder()
                .delta(QtyDelta.of(qty.negate(), ZERO, ZERO, qty.negate()))
                .locationId(source.getLocationId()).locationCode(source.getLocationCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.TRANSFER_OUT).direction(Direction.OUT).changeQty(qty)
                        .sourceType(SourceType.TRANSFER).sourceId(param.getSourceId())
                        .sourceItemId(param.getSourceItemId()).relatedOrderNo(param.getRelatedOrderNo())
                        .reason(param.getReason()).remark(param.getRemark())
                        .build())
                .build());

        Lpn target = createInTransitLpn(source, param, qty, context.getOperator());
        WarehouseSnapshot targetWh = warehouseSnapshot(target.getWarehouseId());
        LpnSnapshot targetSnapshot = LpnSnapshot.builder()
                .availableBefore(ZERO).availableAfter(qty)
                .lockedBefore(ZERO).lockedAfter(ZERO)
                .frozenBefore(ZERO).frozenAfter(ZERO)
                .totalBefore(ZERO).totalAfter(qty)
                .build();
        StockRecordService.StockRecordDTO targetRecord = appendRecord(target, RecordReq.builder()
                .bizType(StockBizType.TRANSFER_IN).direction(Direction.IN).changeQty(qty)
                .sourceType(SourceType.TRANSFER).sourceId(param.getSourceId())
                .sourceItemId(param.getSourceItemId()).relatedOrderNo(param.getRelatedOrderNo())
                .reason(param.getReason()).remark(param.getRemark())
                .snapshot(QuantitySnapshot.builder()
                        .wh(shift(targetWh, qty, ZERO, ZERO)).lpn(targetSnapshot).build())
                .operator(context.getOperator())
                .build());
        publishLpn(null, target, context.getOperator());

        return ProcessResult.success(TransferDTO.builder()
                .sourceLpn(sourceChange.getLpn())
                .sourceRecord(sourceChange.getStockRecord())
                .targetLpn(beanConverter.fromLpn(target))
                .targetRecord(targetRecord)
                .build());
    }

    /** 在调入仓新建在途 LPN：沿用源容器形态与批次 / 效期，数量取本次调拨量。 */
    private Lpn createInTransitLpn(Lpn source, Param param, BigDecimal qty, WebOperator operator) {
        Warehouse targetWarehouse = warehouseMapper.selectById(param.getToWarehouseId());
        Zssert.checkNonNull(targetWarehouse, ResultCode.ENTITY_NOT_FOUND, "调入仓不存在");
        Zssert.check(targetWarehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "调入仓已停用");

        String code = StringUtils.isBlank(param.getTargetLpnCode())
                ? seqnoClient.next(Lpn.SEQNO_SCENE) : param.getTargetLpnCode().trim();
        Zssert.check(lpnMapper.selectCount(Wrappers.<Lpn>lambdaQuery()
                        .eq(Lpn::getWarehouseId, targetWarehouse.getId())
                        .eq(Lpn::getCode, code)) == 0,
                ResultCode.INVALID_PARAMS, "调入仓 LPN 号[{}]已存在", code);

        Lpn target = Lpn.builder()
                .code(code)
                .lpnType(Optional.ofNullable(param.getLpnType()).orElse(source.getLpnType()))
                .warehouseId(targetWarehouse.getId())
                .warehouseName(targetWarehouse.getName())
                .locationId(null)
                .locationCode("")
                .skuId(source.getSkuId())
                .skuCode(source.getSkuCode())
                .skuName(source.getSkuName())
                .batchNo(source.getBatchNo())
                .productionDate(source.getProductionDate())
                .expiryDate(source.getExpiryDate())
                .unitWeight(source.getUnitWeight())
                .unitVolume(source.getUnitVolume())
                .availableQty(qty)
                .lockedQty(ZERO)
                .frozenQty(ZERO)
                .totalQty(qty)
                .remark(param.getRemark())
                .version(0)
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .modifier(operator.getOperatorName())
                .modifierId(operator.getOperatorId())
                .build();
        try {
            lpnMapper.insert(target);
        } catch (DuplicateKeyException e) {
            throw ResultCode.INVALID_PARAMS.toException("调入仓 LPN 号[{}]已存在", code);
        }
        return target;
    }

    @Data
    public static class Param {
        Integer version;
        BigDecimal qty;
        Long fromWarehouseId;
        Long toWarehouseId;
        /** 可空：不传按发号器生成调入仓 LPN 号 */
        String targetLpnCode;
        Lpn.LpnType lpnType;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }
}
