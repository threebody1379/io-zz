package io.zz.wms.core.processor;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.LocationMapper;
import io.zz.wms.core.dao.StockFreezeMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.dao.ZoneMapper;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.domain.StockFreeze.FreezeStatus;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.LpnSnapshot;
import io.zz.wms.core.domain.StockRecord.QuantitySnapshot;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.domain.StockRecord.WarehouseSnapshot;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.domain.Zone;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.StockFreezeService;
import io.zz.wms.core.service.StockRecordService;
import io.zz.wms.core.service.StockService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 库存处理器公共支撑：数量写原语回调、快照聚合、流水和事件；处理器只保留动作本身的校验与编排。
 */
@Component
@RequiredArgsConstructor
public class StockProcessorSupport {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final WarehouseMapper warehouseMapper;
    private final LocationMapper locationMapper;
    private final ZoneMapper zoneMapper;
    private final LpnMapper lpnMapper;
    private final StockFreezeMapper stockFreezeMapper;
    private final StockRecordService stockRecordService;
    private final EventProducer eventProducer;
    private final StockService stockService;

    /** CAS 改 LPN + 写流水 + 发事件，处理器只传本次增减量。 */
    public StockProcessor.ChangeDTO applyChange(StockProcessor.ProcessContext context, Lpn before,
                                                BigDecimal availableDelta, BigDecimal lockedDelta,
                                                BigDecimal frozenDelta, BigDecimal totalDelta,
                                                Long locationId, String locationCode,
                                                StockBizType bizType, Direction direction, BigDecimal changeQty,
                                                Long targetLocationId, String targetLocationCode,
                                                SourceType sourceType, Long sourceId, Long sourceItemId,
                                                String relatedOrderNo, String reason, String remark,
                                                Long freezeId, String freezeNo) {
        WarehouseSnapshot whBefore = warehouseSnapshot(before.getWarehouseId());
        StockService.QtyDTO qty = stockService.applyQty(StockService.ApplyQtyParam.builder()
                .lpnId(before.getId())
                .version(before.getVersion())
                .availableDelta(availableDelta)
                .lockedDelta(lockedDelta)
                .frozenDelta(frozenDelta)
                .totalDelta(totalDelta)
                .locationId(locationId)
                .locationCode(locationCode)
                .operator(context.getOperator())
                .build());

        LpnSnapshot lpnSnapshot = LpnSnapshot.builder()
                .availableBefore(nvl(qty.getBefore().getAvailableQty())).availableAfter(nvl(qty.getAfter().getAvailableQty()))
                .lockedBefore(nvl(qty.getBefore().getLockedQty())).lockedAfter(nvl(qty.getAfter().getLockedQty()))
                .frozenBefore(nvl(qty.getBefore().getFrozenQty())).frozenAfter(nvl(qty.getAfter().getFrozenQty()))
                .totalBefore(nvl(qty.getBefore().getTotalQty())).totalAfter(nvl(qty.getAfter().getTotalQty()))
                .build();
        StockRecordService.StockRecordDTO record = appendRecord(qty.getBefore(), bizType, direction, changeQty,
                targetLocationId, targetLocationCode, sourceType, sourceId, sourceItemId,
                relatedOrderNo, reason, remark, freezeId, freezeNo,
                QuantitySnapshot.builder()
                        .wh(shift(whBefore, availableDelta, lockedDelta, frozenDelta))
                        .lpn(lpnSnapshot)
                        .build(),
                context.getOperator());
        publishLpn(qty.getBefore(), qty.getAfter(), context.getOperator());
        return StockProcessor.ChangeDTO.builder()
                .lpn(beanConverter.fromLpn(qty.getAfter()))
                .stockRecord(record)
                .build();
    }

    /** 首次收货：建 LPN 后写流水，数量快照从 0 起。 */
    public StockProcessor.ChangeDTO createLpnAndRecord(Lpn lpn, StockBizType bizType, BigDecimal qty,
                                                       SourceType sourceType, Long sourceId, Long sourceItemId,
                                                       String relatedOrderNo, String reason, String remark,
                                                       WebOperator operator) {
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
        StockRecordService.StockRecordDTO record = appendRecord(lpn, bizType, Direction.IN, qty,
                null, null, sourceType, sourceId, sourceItemId, relatedOrderNo, reason, remark,
                null, null,
                QuantitySnapshot.builder().wh(shift(whBefore, qty, ZERO, ZERO)).lpn(snapshot).build(),
                operator);
        publishLpn(null, lpn, operator);
        return StockProcessor.ChangeDTO.builder()
                .lpn(beanConverter.fromLpn(lpn))
                .stockRecord(record)
                .build();
    }

    public String nextLpnCode() {
        return seqnoClient.next(Lpn.SEQNO_SCENE);
    }

    public String nextFreezeCode() {
        return seqnoClient.next(StockFreeze.SEQNO_SCENE);
    }

    public Lpn requireLpn(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "LPN id 不能为空");
        Lpn lpn = lpnMapper.selectById(id);
        Zssert.checkNonNull(lpn, ResultCode.ENTITY_NOT_FOUND, "LPN 不存在");
        return lpn;
    }

    public Warehouse requireWarehouse(Long id) {
        Warehouse warehouse = warehouseMapper.selectById(id);
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        return warehouse;
    }

    public Location checkTargetLocation(Long locationId, Long warehouseId, boolean required) {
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

    public void checkLpnCodeUnique(Long warehouseId, String code) {
        Zssert.check(lpnMapper.selectCount(Wrappers.<Lpn>lambdaQuery()
                        .eq(Lpn::getWarehouseId, warehouseId)
                        .eq(Lpn::getCode, code)) == 0,
                ResultCode.INVALID_PARAMS, "仓库内 LPN 号[{}]已存在", code);
    }

    public void checkLpnVersion(Lpn lpn, Integer expected) {
        if (expected != null) {
            Zssert.check(Objects.equals(lpn.getVersion(), expected), ResultCode.INVALID_PARAMS,
                    "LPN 版本冲突，请刷新后重试");
        }
    }

    public void checkOrderSource(SourceType sourceType, Long sourceId, Long sourceItemId,
                                 String relatedOrderNo, boolean needItemId) {
        Zssert.check(sourceType == SourceType.OUTBOUND,
                ResultCode.INVALID_PARAMS, "订单占用 / 释放 / 出库的来源类型必须为 OUTBOUND");
        Zssert.checkNonNull(sourceId, ResultCode.INVALID_PARAMS, "来源出库单 id 不能为空");
        if (needItemId) {
            Zssert.checkNonNull(sourceItemId, ResultCode.INVALID_PARAMS, "来源出库单明细 id 不能为空");
        }
        Zssert.checkStringNotEmpty(relatedOrderNo, ResultCode.INVALID_PARAMS, "关联业务单号不能为空");
    }

    public SourceType checkSourceType(SourceType sourceType) {
        return sourceType == null ? SourceType.SYSTEM : sourceType;
    }

    public BigDecimal positive(BigDecimal value, String name) {
        Zssert.checkNonNull(value, ResultCode.INVALID_PARAMS, name + "不能为空");
        Zssert.check(value.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, name + "必须大于 0");
        return value;
    }

    public BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    public int versionOf(Object entity, Integer expected) {
        Integer current = entity instanceof Lpn lpn ? lpn.getVersion()
                : entity instanceof StockFreeze freeze ? freeze.getVersion() : null;
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "数据缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "版本冲突，请刷新后重试");
        }
        return current;
    }

    public StockFreeze requireFreeze(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "冻结单 id 不能为空");
        StockFreeze freeze = stockFreezeMapper.selectById(id);
        Zssert.checkNonNull(freeze, ResultCode.ENTITY_NOT_FOUND, "冻结单不存在");
        return freeze;
    }

    public StockFreeze saveFreeze(StockFreeze freeze) {
        stockFreezeMapper.insert(freeze);
        return freeze;
    }

    public StockFreeze reloadFreeze(Long id) {
        return stockFreezeMapper.selectById(id);
    }

    public int updateFreeze(StockFreeze freeze, Integer expected, BigDecimal released,
                            FreezeStatus status, WebOperator operator) {
        return stockFreezeMapper.update(Wrappers.<StockFreeze>lambdaUpdate()
                .eq(StockFreeze::getId, freeze.getId())
                .eq(StockFreeze::getVersion, expected)
                .set(StockFreeze::getReleasedQty, released)
                .set(StockFreeze::getStatus, status)
                .set(StockFreeze::getReleaseTime,
                        status == FreezeStatus.RELEASED ? LocalDateTime.now() : null)
                .set(StockFreeze::getVersion, expected + 1)
                .set(StockFreeze::getModifier, operator.getOperatorName())
                .set(StockFreeze::getModifierId, operator.getOperatorId()));
    }

    public void publishFreeze(StockFreeze before, StockFreezeService.StockFreezeDTO after, WebOperator operator) {
        eventProducer.send(CoreEventCode.STOCK_FREEZE_UPSERTED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.STOCK_FREEZE.name())
                .refId(before.getId())
                .newValue(after == null ? beanConverter.fromStockFreeze(before) : after)
                .oldValue(after == null ? null : before)
                .operator(operator)
                .build());
    }

    public StockFreezeService.StockFreezeDTO fromFreeze(StockFreeze freeze) {
        return beanConverter.fromStockFreeze(freeze);
    }

    /** wh.* 快照仅用于审计，聚合 LPN 得到，不参与数量分配或扣减判断。 */
    private WarehouseSnapshot warehouseSnapshot(Long warehouseId) {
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

    private StockRecordService.StockRecordDTO appendRecord(Lpn lpn, StockBizType bizType, Direction direction, BigDecimal changeQty,
                                     Long targetLocationId, String targetLocationCode,
                                     SourceType sourceType, Long sourceId, Long sourceItemId,
                                     String relatedOrderNo, String reason, String remark,
                                     Long freezeId, String freezeNo, QuantitySnapshot snapshot,
                                     WebOperator operator) {
        StockRecord record = StockRecord.builder()
                .code(seqnoClient.next(StockRecord.SEQNO_SCENE))
                .warehouseId(lpn.getWarehouseId())
                .warehouseName(lpn.getWarehouseName())
                .locationId(lpn.getLocationId())
                .locationCode(lpn.getLocationCode() == null ? "" : lpn.getLocationCode())
                .targetLocationId(targetLocationId)
                .targetLocationCode(targetLocationCode)
                .lpnId(lpn.getId())
                .lpnCode(lpn.getCode())
                .batchNo(lpn.getBatchNo())
                .productionDate(lpn.getProductionDate())
                .expiryDate(lpn.getExpiryDate())
                .skuId(lpn.getSkuId())
                .skuCode(lpn.getSkuCode())
                .skuName(lpn.getSkuName())
                .bizType(bizType)
                .direction(direction)
                .changeQty(changeQty)
                .sourceType(checkSourceType(sourceType))
                .sourceId(sourceId)
                .sourceItemId(sourceItemId)
                .quantitySnapshot(snapshot)
                .relatedOrderNo(relatedOrderNo)
                .freezeId(freezeId)
                .freezeNo(freezeNo)
                .reason(reason)
                .remark(remark)
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .build();
        return stockRecordService.upsert(StockRecordService.UpsertReq.builder()
                .stockRecord(record)
                .operator(operator)
                .build()).getStockRecord();
    }

    private void publishLpn(Lpn before, Lpn after, WebOperator operator) {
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

    private WarehouseSnapshot shift(WarehouseSnapshot before, BigDecimal available,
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
}
