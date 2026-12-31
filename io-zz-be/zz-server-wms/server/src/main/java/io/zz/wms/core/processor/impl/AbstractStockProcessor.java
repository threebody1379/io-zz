package io.zz.wms.core.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LocationMapper;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockFreezeMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.dao.ZoneMapper;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.LpnSnapshot;
import io.zz.wms.core.domain.StockRecord.QuantitySnapshot;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.domain.StockRecord.WarehouseSnapshot;
import io.zz.wms.core.domain.Zone;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.StockFreezeService;
import io.zz.wms.core.service.StockRecordService;
import io.zz.wms.core.service.StockService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 库存处理器基类：承载多个动作共用的数量写原语、快照 / 流水 / 事件与通用校验，
 * 各动作特有的校验与编排留在自己的 processor 中。
 * <p>
 * 公共依赖用字段注入提供，避免每个子类的构造器都要重复声明这些依赖。
 */
public abstract class AbstractStockProcessor implements StockProcessor {

    protected static final BigDecimal ZERO = BigDecimal.ZERO;

    @Autowired
    protected BeanConverter beanConverter;
    @Autowired
    protected SeqnoClient seqnoClient;
    @Autowired
    protected WarehouseMapper warehouseMapper;
    @Autowired
    protected LocationMapper locationMapper;
    @Autowired
    protected ZoneMapper zoneMapper;
    @Autowired
    protected LpnMapper lpnMapper;
    @Autowired
    protected StockFreezeMapper stockFreezeMapper;
    @Autowired
    protected StockRecordService stockRecordService;
    @Autowired
    protected EventProducer eventProducer;
    @Autowired
    protected StockService stockService;

    /** CAS 改 LPN + 写流水 + 发事件，处理器只传本次增减量与流水口径。 */
    protected StockProcessor.ChangeDTO applyChange(StockProcessor.ProcessContext context, Lpn before, ChangeReq req) {
        QtyDelta delta = req.getDelta();
        WarehouseSnapshot whBefore = warehouseSnapshot(before.getWarehouseId());
        StockService.QtyDTO qty = stockService.applyQty(StockService.ApplyQtyParam.builder()
                .lpnId(before.getId())
                .version(before.getVersion())
                .availableDelta(delta.getAvailable())
                .lockedDelta(delta.getLocked())
                .frozenDelta(delta.getFrozen())
                .totalDelta(delta.getTotal())
                .locationId(req.getLocationId())
                .locationCode(req.getLocationCode())
                .operator(context.getOperator())
                .build());

        LpnSnapshot lpnSnapshot = LpnSnapshot.builder()
                .availableBefore(nvl(qty.getBefore().getAvailableQty())).availableAfter(nvl(qty.getAfter().getAvailableQty()))
                .lockedBefore(nvl(qty.getBefore().getLockedQty())).lockedAfter(nvl(qty.getAfter().getLockedQty()))
                .frozenBefore(nvl(qty.getBefore().getFrozenQty())).frozenAfter(nvl(qty.getAfter().getFrozenQty()))
                .totalBefore(nvl(qty.getBefore().getTotalQty())).totalAfter(nvl(qty.getAfter().getTotalQty()))
                .build();
        RecordReq recordReq = req.getRecord().toBuilder()
                .snapshot(QuantitySnapshot.builder()
                        .wh(shift(whBefore, delta.getAvailable(), delta.getLocked(), delta.getFrozen()))
                        .lpn(lpnSnapshot)
                        .build())
                .operator(context.getOperator())
                .build();
        StockRecordService.StockRecordDTO record = appendRecord(qty.getBefore(), recordReq);
        publishLpn(qty.getBefore(), qty.getAfter(), context.getOperator());
        return StockProcessor.ChangeDTO.builder()
                .lpn(beanConverter.fromLpn(qty.getAfter()))
                .stockRecord(record)
                .build();
    }

    protected Location checkTargetLocation(Long locationId, Long warehouseId, boolean required) {
        if (locationId == null) {
            Zssert.check(!required, ResultCode.INVALID_PARAMS, "目标库位不能为空");
            return null;
        }
        Location location = locationMapper.selectById(locationId);
        Zssert.checkNonNull(location, ResultCode.ENTITY_NOT_FOUND, "库位不存在");
        Zssert.check(Objects.equals(location.getWarehouseId(), warehouseId), ResultCode.INVALID_PARAMS,
                "库位与 LPN 不属于同一仓库");
        Zssert.check(location.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "目标库位已停用");
        if (location.getZoneId() != null) {
            Zone zone = zoneMapper.selectById(location.getZoneId());
            Zssert.check(zone != null && zone.getStatus() != EnableEnum.DISABLE,
                    ResultCode.INVALID_PARAMS, "目标库位所属库区已停用");
        }
        return location;
    }

    protected void checkLpnVersion(Lpn lpn, Integer expected) {
        if (expected != null) {
            Zssert.check(Objects.equals(lpn.getVersion(), expected), ResultCode.INVALID_PARAMS,
                    "LPN 版本冲突，请刷新后重试");
        }
    }

    protected void checkOrderSource(SourceType sourceType, Long sourceId, Long sourceItemId,
                                    String relatedOrderNo, boolean needItemId) {
        Zssert.check(sourceType == SourceType.OUTBOUND,
                ResultCode.INVALID_PARAMS, "订单占用 / 释放 / 出库的来源类型必须为 OUTBOUND");
        Zssert.checkNonNull(sourceId, ResultCode.INVALID_PARAMS, "来源出库单 id 不能为空");
        if (needItemId) {
            Zssert.checkNonNull(sourceItemId, ResultCode.INVALID_PARAMS, "来源出库单明细 id 不能为空");
        }
        Zssert.checkStringNotEmpty(relatedOrderNo, ResultCode.INVALID_PARAMS, "关联业务单号不能为空");
    }

    protected BigDecimal positive(BigDecimal value, String name) {
        Zssert.checkNonNull(value, ResultCode.INVALID_PARAMS, name + "不能为空");
        Zssert.check(value.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, name + "必须大于 0");
        return value;
    }

    protected BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    protected void publishFreeze(StockFreeze before, StockFreezeService.StockFreezeDTO after, WebOperator operator) {
        eventProducer.send(CoreEventCode.STOCK_FREEZE_UPSERTED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.STOCK_FREEZE.name())
                .refId(before.getId())
                .newValue(after == null ? beanConverter.fromStockFreeze(before) : after)
                .oldValue(after == null ? null : before)
                .operator(operator)
                .build());
    }

    protected StockFreezeService.StockFreezeDTO fromFreeze(StockFreeze freeze) {
        return beanConverter.fromStockFreeze(freeze);
    }

    private SourceType checkSourceType(SourceType sourceType) {
        return sourceType == null ? SourceType.SYSTEM : sourceType;
    }

    /** wh.* 快照仅用于审计，聚合 LPN 得到，不参与数量分配或扣减判断。 */
    protected WarehouseSnapshot warehouseSnapshot(Long warehouseId) {
        SimpleStatHelper.StatReq statReq = SimpleStatHelper.StatReq.builder()
                .items(List.of(
                        sumItem("availableQty", "available"),
                        sumItem("lockedQty", "locked"),
                        sumItem("frozenQty", "frozen")))
                .build();
        Map<String, Object> row = SimpleStatHelper.simpleStat(Lpn.class, lpnMapper,
                Wrappers.<Lpn>query().eq("warehouse_id", warehouseId), statReq);
        return WarehouseSnapshot.builder()
                .availableBefore(decimal(row.get("available")))
                .lockedBefore(decimal(row.get("locked")))
                .frozenBefore(decimal(row.get("frozen")))
                .availableAfter(decimal(row.get("available")))
                .lockedAfter(decimal(row.get("locked")))
                .frozenAfter(decimal(row.get("frozen")))
                .build();
    }

    protected StockRecordService.StockRecordDTO appendRecord(Lpn lpn, RecordReq req) {
        WebOperator operator = req.getOperator();
        StockRecord record = StockRecord.builder()
                .code(seqnoClient.next(StockRecord.SEQNO_SCENE))
                .warehouseId(lpn.getWarehouseId())
                .warehouseName(lpn.getWarehouseName())
                .locationId(lpn.getLocationId())
                .locationCode(lpn.getLocationCode() == null ? "" : lpn.getLocationCode())
                .targetLocationId(req.getTargetLocationId())
                .targetLocationCode(req.getTargetLocationCode())
                .lpnId(lpn.getId())
                .lpnCode(lpn.getCode())
                .batchNo(lpn.getBatchNo())
                .productionDate(lpn.getProductionDate())
                .expiryDate(lpn.getExpiryDate())
                .skuId(lpn.getSkuId())
                .skuCode(lpn.getSkuCode())
                .skuName(lpn.getSkuName())
                .bizType(req.getBizType())
                .direction(req.getDirection())
                .changeQty(req.getChangeQty())
                .sourceType(checkSourceType(req.getSourceType()))
                .sourceId(req.getSourceId())
                .sourceItemId(req.getSourceItemId())
                .quantitySnapshot(req.getSnapshot())
                .relatedOrderNo(req.getRelatedOrderNo())
                .freezeId(req.getFreezeId())
                .freezeNo(req.getFreezeNo())
                .reason(req.getReason())
                .remark(req.getRemark())
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .build();
        return stockRecordService.upsert(StockRecordService.UpsertReq.builder()
                .stockRecord(record)
                .operator(operator)
                .build()).getStockRecord();
    }

    protected void publishLpn(Lpn before, Lpn after, WebOperator operator) {
        eventProducer.send(CoreEventCode.LPN_UPSERTED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.LPN.name())
                .refId(after.getId())
                .newValue(beanConverter.fromLpn(after))
                .oldValue(before == null ? null : beanConverter.fromLpn(before))
                .operator(operator)
                .build());
    }

    private SimpleStatHelper.StatReqItem sumItem(String field, String alias) {
        return SimpleStatHelper.StatReqItem.builder()
                .field(field)
                .statType(SimpleStatHelper.StatType.SUM)
                .alias(alias)
                .build();
    }

    protected WarehouseSnapshot shift(WarehouseSnapshot before, BigDecimal available,
                                      BigDecimal locked, BigDecimal frozen) {
        return WarehouseSnapshot.builder()
                .availableBefore(before.getAvailableBefore()).availableAfter(nvl(before.getAvailableBefore()).add(available))
                .lockedBefore(before.getLockedBefore()).lockedAfter(nvl(before.getLockedBefore()).add(locked))
                .frozenBefore(before.getFrozenBefore()).frozenAfter(nvl(before.getFrozenBefore()).add(frozen))
                .build();
    }

    private BigDecimal decimal(Object value) {
        if (value == null) {
            return ZERO;
        }
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    /** 本次库存变更的四项数量增减量。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QtyDelta {
        private BigDecimal available;
        private BigDecimal locked;
        private BigDecimal frozen;
        private BigDecimal total;

        public static QtyDelta of(BigDecimal available, BigDecimal locked, BigDecimal frozen, BigDecimal total) {
            return QtyDelta.builder()
                    .available(available).locked(locked).frozen(frozen).total(total)
                    .build();
        }
    }

    /** 库存流水的口径：业务类型、数量、来源与冻结单信息；快照与操作人由基类补齐。 */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecordReq {
        private StockBizType bizType;
        private Direction direction;
        private BigDecimal changeQty;
        private Long targetLocationId;
        private String targetLocationCode;
        private SourceType sourceType;
        private Long sourceId;
        private Long sourceItemId;
        private String relatedOrderNo;
        private String reason;
        private String remark;
        private Long freezeId;
        private String freezeNo;
        private QuantitySnapshot snapshot;
        private WebOperator operator;
    }

    /** 一次库存变更：四项增减量、写入 LPN 的位置，以及对应的流水口径。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChangeReq {
        private QtyDelta delta;
        private Long locationId;
        private String locationCode;
        private RecordReq record;
    }
}
