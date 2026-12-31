package io.zz.wms.stocktake.processor;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.LocationMapper;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.stocktake.dao.StockCheckItemMapper;
import io.zz.wms.stocktake.dao.StockCheckMapper;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.ScopeType;
import io.zz.wms.stocktake.domain.StockCheckItem;
import io.zz.wms.stocktake.event.inner.StockCheckEventCode;
import io.zz.wms.stocktake.service.StockCheckService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 盘点流程公共支撑：单据 CAS 推进、明细作业量回写、实时差异计算、LPN 范围取数与 ADJUST 调账。
 * <p>
 * 所有方法在 {@link StockCheckService#process} 的同一事务内被调用；任一失败由入口整体回滚。
 * 账面数量只从 LPN 读取，差异为派生值不落库；库存变更统一回调 core 的 StockService。
 */
@Component
@RequiredArgsConstructor
public class StockCheckFlowSupport {

    private static final int MAX_ITEMS = 10000;

    private final StockCheckMapper stockCheckMapper;
    private final StockCheckItemMapper stockCheckItemMapper;
    private final LpnMapper lpnMapper;
    private final LocationMapper locationMapper;
    private final StockService stockService;
    private final EventProducer eventProducer;
    private final StockCheckService stockCheckService;

    public int versionOf(StockCheckService.StockCheckDTO check, Integer expected) {
        Integer current = check.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "数据缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "盘点单已被他人修改，请刷新后重试");
        }
        return current;
    }

    /** 按期望版本推进盘点单字段（version CAS），返回推进后的单据并发布变更事件。 */
    public StockCheckService.StockCheckDTO updateCheck(StockCheckService.StockCheckDTO before, int version,
                                                        WebOperator operator,
                                                        Consumer<LambdaUpdateWrapper<StockCheck>> fields) {
        LambdaUpdateWrapper<StockCheck> updater = Wrappers.<StockCheck>lambdaUpdate()
                .eq(StockCheck::getId, before.getId())
                .eq(StockCheck::getVersion, version)
                .set(StockCheck::getVersion, version + 1)
                .set(StockCheck::getModifier, operator.getOperatorName())
                .set(StockCheck::getModifierId, operator.getOperatorId());
        fields.accept(updater);
        Zssert.check(stockCheckMapper.update(updater) == 1, ResultCode.INVALID_PARAMS,
                "盘点单已被他人修改，请刷新后重试");
        StockCheckService.StockCheckDTO after = reload(before.getId());
        publish(before, after, operator);
        return after;
    }

    /** 只发事件不推进单据（用于明细变更但表头状态未变化的场景）。 */
    public void publish(StockCheckService.StockCheckDTO before,
                        StockCheckService.StockCheckDTO after, WebOperator operator) {
        eventProducer.send(StockCheckEventCode.STOCK_CHECK_UPSERTED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.STOCK_CHECK.name())
                .refId(after.getId())
                .newValue(after)
                .oldValue(before)
                .operator(operator)
                .build());
    }

    public StockCheckService.StockCheckDTO reload(Long checkId) {
        return stockCheckService.list(StockCheckService.ListReq.builder().id(checkId).build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("盘点单不存在"));
    }

    /** 盘点单下全部明细（按行号升序）；子表入口已由父单 checkId 限定归属。 */
    public List<StockCheckItem> itemsOfCheck(Long checkId) {
        return stockCheckItemMapper.selectList(Wrappers.<StockCheckItem>lambdaQuery()
                .eq(StockCheckItem::getCheckId, checkId)
                .orderByAsc(StockCheckItem::getLineNo)
                .last("limit " + MAX_ITEMS));
    }

    /** 按 id 批量取本单明细，任一不存在即拒绝，防止跨单 / 跨租户越权。 */
    public List<StockCheckItem> requireItems(Long checkId, Collection<Long> itemIds) {
        Zssert.check(!CollectionUtils.isEmpty(itemIds), ResultCode.INVALID_PARAMS, "盘点明细不能为空");
        List<StockCheckItem> items = stockCheckItemMapper.selectList(Wrappers.<StockCheckItem>lambdaQuery()
                .eq(StockCheckItem::getCheckId, checkId)
                .in(StockCheckItem::getId, itemIds)
                .last("limit " + MAX_ITEMS));
        Zssert.check(items.size() == itemIds.stream().distinct().count(),
                ResultCode.ENTITY_NOT_FOUND, "盘点明细不存在或不属于当前盘点单");
        return items;
    }

    public StockCheckItem requireItem(Long checkId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "盘点明细 id 不能为空");
        StockCheckItem item = stockCheckItemMapper.selectOne(Wrappers.<StockCheckItem>lambdaQuery()
                .eq(StockCheckItem::getId, itemId)
                .eq(StockCheckItem::getCheckId, checkId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "盘点明细不存在");
        return item;
    }

    /** 按盘点范围查在库 LPN（totalQty > 0），只生成盘点行、不记录账面快照。 */
    public List<Lpn> lpnsInScope(StockCheckService.StockCheckDTO check) {
        LambdaQueryWrapper<Lpn> query = Wrappers.<Lpn>lambdaQuery()
                .eq(Lpn::getWarehouseId, check.getWarehouseId())
                .gt(Lpn::getTotalQty, BigDecimal.ZERO)
                .orderByAsc(Lpn::getId)
                .last("limit " + MAX_ITEMS);
        if (check.getScopeType() == ScopeType.LOCATION) {
            query.eq(Lpn::getLocationId, check.getScopeId());
        } else if (check.getScopeType() == ScopeType.ZONE) {
            List<Long> locationIds = locationMapper.selectList(Wrappers.<Location>lambdaQuery()
                            .select(Location::getId)
                            .eq(Location::getWarehouseId, check.getWarehouseId())
                            .eq(Location::getZoneId, check.getScopeId()))
                    .stream().map(Location::getId).toList();
            Zssert.check(!locationIds.isEmpty(), ResultCode.INVALID_PARAMS, "盘点库区内没有库位");
            query.in(Lpn::getLocationId, locationIds);
        }
        List<Lpn> lpns = lpnMapper.selectList(query);
        Zssert.check(lpns.size() < MAX_ITEMS, ResultCode.INVALID_PARAMS,
                "盘点范围内 LPN 超过 " + MAX_ITEMS + " 条，请缩小盘点范围");
        return lpns;
    }

    /** 批量插入自动生成的盘点明细；实盘 / 复盘数量留空等待作业录入。 */
    public void insertItems(StockCheck check, List<StockCheckItem> items, WebOperator operator) {
        if (CollectionUtils.isEmpty(items)) {
            return;
        }
        items.forEach(item -> {
            item.setCheckId(check.getId());
            item.setActualQty(BigDecimal.ZERO);
            item.setRecheckQty(null);
            item.setVersion(0);
            item.setCreator(operator.getOperatorName());
            item.setCreatorId(operator.getOperatorId());
            item.setModifier(operator.getOperatorName());
            item.setModifierId(operator.getOperatorId());
        });
        stockCheckItemMapper.insert(items);
    }

    /** 录入实盘 / 复盘数量：逐行 version CAS，禁止直接改库存数量。 */
    public List<StockCheckItem> updateQty(StockCheckService.StockCheckDTO check, List<QtyRow> rows,
                                          boolean recount, WebOperator operator) {
        Zssert.check(!CollectionUtils.isEmpty(rows), ResultCode.INVALID_PARAMS, "盘点明细不能为空");
        List<Long> ids = rows.stream().map(QtyRow::getItemId).toList();
        Zssert.check(ids.stream().distinct().count() == ids.size(), ResultCode.INVALID_PARAMS, "盘点明细行重复");
        List<StockCheckItem> before = requireItems(check.getId(), ids);
        Map<Long, StockCheckItem> byId = before.stream()
                .collect(java.util.stream.Collectors.toMap(StockCheckItem::getId, e -> e));

        rows.forEach(row -> {
            Zssert.checkNonNull(row.getQty(), ResultCode.INVALID_PARAMS, "实盘数量不能为空");
            Zssert.check(row.getQty().compareTo(BigDecimal.ZERO) >= 0,
                    ResultCode.INVALID_PARAMS, "实盘数量不能为负");
            StockCheckItem item = byId.get(row.getItemId());
            int version = versionOfItem(item, row.getVersion());
            LambdaUpdateWrapper<StockCheckItem> updater = Wrappers.<StockCheckItem>lambdaUpdate()
                    .eq(StockCheckItem::getId, item.getId())
                    .eq(StockCheckItem::getVersion, version)
                    .set(StockCheckItem::getVersion, version + 1)
                    .set(recount ? StockCheckItem::getRecheckQty : StockCheckItem::getActualQty, row.getQty())
                    .set(StockCheckItem::getModifier, operator.getOperatorName())
                    .set(StockCheckItem::getModifierId, operator.getOperatorId());
            if (row.getRemark() != null) {
                updater.set(StockCheckItem::getRemark, row.getRemark());
            }
            Zssert.check(stockCheckItemMapper.update(updater) == 1, ResultCode.INVALID_PARAMS,
                    "盘点明细已被他人修改，请刷新后重试");
        });
        return stockCheckItemMapper.selectList(Wrappers.<StockCheckItem>lambdaQuery()
                .in(StockCheckItem::getId, ids)
                .orderByAsc(StockCheckItem::getLineNo)
                .last("limit " + MAX_ITEMS));
    }

    /** 明细必须绑定有效 LPN，且 LPN 与盘点仓库 / 库位一致。 */
    public Lpn requireLpn(StockCheckItem item, Long warehouseId) {
        Zssert.checkNonNull(item.getLpnId(), ResultCode.INVALID_PARAMS,
                "明细[{}]未绑定 LPN，无法计算账面与调账", item.getLineNo());
        Lpn lpn = lpnMapper.selectById(item.getLpnId());
        Zssert.checkNonNull(lpn, ResultCode.ENTITY_NOT_FOUND, "LPN 不存在");
        Zssert.check(Objects.equals(lpn.getWarehouseId(), warehouseId),
                ResultCode.INVALID_PARAMS, "LPN 与盘点仓库不一致");
        if (item.getLocationId() != null) {
            Zssert.check(Objects.equals(lpn.getLocationId(), item.getLocationId()),
                    ResultCode.INVALID_PARAMS, "明细库位与 LPN 当前库位不一致");
        }
        return lpn;
    }

    /** 差异确认：按实时账面差额走 core ADJUST，LPN version CAS 由 core 保证。 */
    public StockProcessor.ChangeDTO adjust(StockCheckService.StockCheckDTO check,
                                           StockCheckService.ItemDiffDTO diff, Integer lpnVersion,
                                           String reason, String remark, WebOperator operator) {
        Zssert.checkNonNull(diff.getDiffQty(), ResultCode.INVALID_PARAMS, "无法计算账面差异");
        Zssert.check(diff.getDiffQty().compareTo(BigDecimal.ZERO) != 0,
                ResultCode.INVALID_PARAMS, "差异为 0，无需调账");
        Zssert.checkNonNull(lpnVersion, ResultCode.INVALID_PARAMS, "差异明细必须携带 LPN 版本号");
        Map<String, Object> params = new HashMap<>();
        params.put("version", lpnVersion);
        params.put("deltaQty", diff.getDiffQty());
        params.put("sourceType", SourceType.STOCK_CHECK);
        params.put("sourceId", check.getId());
        params.put("sourceItemId", diff.getItemId());
        params.put("relatedOrderNo", check.getCode());
        params.put("reason", reason);
        params.put("remark", remark);
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.ADJUST)
                        .lpnId(diff.getLpnId())
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    private int versionOfItem(StockCheckItem item, Integer expected) {
        Integer current = item.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "盘点明细缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "盘点明细已被他人修改，请刷新后重试");
        }
        return current;
    }

    /** 批量计算实时差异；未绑定 LPN 的行返回空账面与空差异，仅展示不参与调账。 */
    public List<StockCheckService.ItemDiffDTO> diffs(StockCheck check, List<StockCheckItem> items) {
        List<StockCheckService.ItemDiffDTO> result = new ArrayList<>();
        for (StockCheckItem item : items) {
            Lpn lpn = item.getLpnId() == null ? null : lpnMapper.selectById(item.getLpnId());
            result.add(diff(check, item, lpn));
        }
        return result;
    }

    public static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 最终实盘数量：已进入复盘取复盘值，否则取实盘值。
     * recheck_qty 数据库默认 0，不能只靠该列是否为空判断是否复盘，必须以表头 recheckFlag 为准。
     */
    public static BigDecimal physicalQty(StockCheck check, StockCheckItem item) {
        return Boolean.TRUE.equals(check.getRecheckFlag()) && item.getRecheckQty() != null
                ? item.getRecheckQty() : nvl(item.getActualQty());
    }

    /** 实时差异派生值：不落库，bookQty 直接取 LPN.totalQty。 */
    public static StockCheckService.ItemDiffDTO diff(StockCheck check, StockCheckItem item, Lpn lpn) {
        BigDecimal bookQty = lpn == null ? null : nvl(lpn.getTotalQty());
        BigDecimal recheckQty = Boolean.TRUE.equals(check.getRecheckFlag()) ? item.getRecheckQty() : null;
        BigDecimal physical = recheckQty == null ? nvl(item.getActualQty()) : recheckQty;
        return StockCheckService.ItemDiffDTO.builder()
                .checkId(item.getCheckId())
                .itemId(item.getId())
                .lineNo(item.getLineNo())
                .locationId(item.getLocationId())
                .locationCode(item.getLocationCode())
                .lpnId(item.getLpnId())
                .lpnCode(item.getLpnCode())
                .skuId(item.getSkuId())
                .skuCode(item.getSkuCode())
                .skuName(item.getSkuName())
                .bookQty(bookQty)
                .actualQty(item.getActualQty())
                .recheckQty(recheckQty)
                .physicalQty(physical)
                .diffQty(bookQty == null ? null : physical.subtract(bookQty))
                .lpnVersion(lpn == null ? null : lpn.getVersion())
                .build();
    }

    /** 实盘 / 复盘录入行。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QtyRow {
        Long itemId;
        Integer version;
        BigDecimal qty;
        String remark;
    }
}
