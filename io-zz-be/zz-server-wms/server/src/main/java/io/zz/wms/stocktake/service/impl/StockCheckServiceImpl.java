package io.zz.wms.stocktake.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LocationMapper;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.dao.ZoneMapper;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.domain.Zone;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.stocktake.dao.StockCheckItemMapper;
import io.zz.wms.stocktake.dao.StockCheckMapper;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.CheckType;
import io.zz.wms.stocktake.domain.StockCheck.ScopeType;
import io.zz.wms.stocktake.domain.StockCheck.StockCheckStatus;
import io.zz.wms.stocktake.domain.StockCheckItem;
import io.zz.wms.stocktake.event.inner.StockCheckEventCode;
import io.zz.wms.stocktake.processor.StockCheckFlowSupport;
import io.zz.wms.stocktake.processor.StockCheckProcessor;
import io.zz.wms.stocktake.service.BeanConverter;
import io.zz.wms.stocktake.service.StockCheckService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 盘点单服务：单据 CRUD + 实时差异查询 + 动作分发；流程编排在 {@link StockCheckProcessor} 中，
 * 库存数量变更统一回调 core 的 StockService（ADJUST），不在盘点侧直接改 LPN。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockCheckServiceImpl extends ServiceImpl<StockCheckMapper, StockCheck> implements StockCheckService {

    private static final Set<String> NULLABLE_FIELDS = Set.of("scopeId", "remark");

    private final BeanConverter beanConverter;
    private final StockCheckItemMapper stockCheckItemMapper;
    private final WarehouseMapper warehouseMapper;
    private final ZoneMapper zoneMapper;
    private final LocationMapper locationMapper;
    private final LpnMapper lpnMapper;
    private final StockRecordMapper stockRecordMapper;
    private final SeqnoClient seqnoClient;
    private final EventProducer eventProducer;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        StockCheck check = req.getCheck();
        Zssert.checkNonNull(check, "盘点单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(check.getWarehouseId(), ResultCode.INVALID_PARAMS, "盘点仓库不能为空");
        Warehouse warehouse = warehouseMapper.selectById(check.getWarehouseId());
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        check.setWarehouseName(warehouse.getName());
        StockCheckDTO exist = check.getId() == null ? null : requireCheck(check.getId());
        if (exist == null) {
            check.setCheckType(Optional.ofNullable(check.getCheckType()).orElse(CheckType.DYNAMIC));
            check.setScopeType(Optional.ofNullable(check.getScopeType()).orElse(ScopeType.WAREHOUSE));
        } else {
            // 编辑时未传的范围字段沿用旧值，避免把按库区 / 库位盘点误改成全仓
            if (check.getCheckType() == null) {
                check.setCheckType(exist.getCheckType());
            }
            if (check.getScopeType() == null) {
                check.setScopeType(exist.getScopeType());
            }
            if (check.getScopeId() == null) {
                check.setScopeId(exist.getScopeId());
            }
        }
        checkScope(check);

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(check.getCode())) {
                check.setCode(seqnoClient.next(StockCheck.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<StockCheck>lambdaQuery()
                            .eq(StockCheck::getCode, check.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "盘点单号[{}]已存在", check.getCode());
            check.setStatus(StockCheckStatus.CREATED);
            check.setRecheckFlag(false);
            check.setVersion(0);
            check.setCreator(req.getOperator().getOperatorName());
            check.setCreatorId(req.getOperator().getOperatorId());
            check.setModifier(req.getOperator().getOperatorName());
            check.setModifierId(req.getOperator().getOperatorId());
            try {
                save(check);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("盘点单号[{}]已存在", check.getCode());
            }
            isChanged = true;
        } else {
            Zssert.check(exist.getStatus() == StockCheckStatus.CREATED, ResultCode.INVALID_PARAMS,
                    "当前状态[{}]不允许编辑盘点单", exist.getStatus());
            checkVersion(exist, check.getVersion());
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(check, "id", "version");
            List<String> nullFields = Optional.ofNullable(req.getUpdateNullFields()).orElse(List.of());
            if (nonNullContent || !nullFields.isEmpty()) {
                boolean locked = update(Wrappers.<StockCheck>lambdaUpdate()
                        .eq(StockCheck::getId, exist.getId())
                        .eq(StockCheck::getVersion, exist.getVersion())
                        .set(StockCheck::getVersion, exist.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "盘点单已被他人修改，请刷新后重试");
            }
            check.setVersion(null);
            check.setCode(exist.getCode());
            check.setStatus(exist.getStatus());
            check.setRecheckFlag(exist.getRecheckFlag());
            check.setModifier(req.getOperator().getOperatorName());
            check.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(check);
            if (!nullFields.isEmpty()) {
                UpdateWrapper<StockCheck> nullUpdater = Wrappers.<StockCheck>update().eq("id", check.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(StockCheck.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        isChanged = saveItems(check, req) || isChanged;
        StockCheckDTO upserted = requireCheck(check.getId());
        if (isChanged) {
            eventProducer.send(StockCheckEventCode.STOCK_CHECK_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.STOCK_CHECK.name())
                    .refId(upserted.getId())
                    .newValue(upserted)
                    .oldValue(exist)
                    .operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().check(upserted).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public StockCheckProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        StockCheckProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        StockCheckDTO check = requireCheck(req.getCheckId());
        StockCheckProcessor processor = applicationContext.getBean(action.getProcessor());
        StockCheckProcessor.ProcessResult result = processor.process(StockCheckProcessor.ProcessContext.builder()
                .action(action)
                .check(check)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    @Override
    public IPage<StockCheckDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<StockCheckDTO> page = page(PageConverter.toMybatis(req, StockCheck.class), req.toQueryWrapper())
                .convert(beanConverter::fromStockCheck);
        assemble(page.getRecords(), req);
        return page;
    }

    @Override
    public List<StockCheckDTO> list(ListReq req) {
        QueryWrapper<StockCheck> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<StockCheckDTO> records = list(wrapper).stream()
                .map(beanConverter::fromStockCheck)
                .toList();
        assemble(records, req);
        return records;
    }

    @Override
    public List<ItemDiffDTO> diff(Long checkId) {
        StockCheckDTO check = requireCheck(checkId);
        List<ItemDiffDTO> result = new ArrayList<>();
        for (StockCheckItem item : flowItems(checkId)) {
            Lpn lpn = item.getLpnId() == null ? null : lpnMapper.selectById(item.getLpnId());
            result.add(StockCheckFlowSupport.diff(check, item, lpn));
        }
        return result;
    }

    private List<StockCheckItem> flowItems(Long checkId) {
        return stockCheckItemMapper.selectList(Wrappers.<StockCheckItem>lambdaQuery()
                .eq(StockCheckItem::getCheckId, checkId)
                .orderByAsc(StockCheckItem::getLineNo)
                .last("limit 10000"));
    }

    private void checkScope(StockCheck check) {
        if (check.getScopeType() == ScopeType.WAREHOUSE) {
            check.setScopeId(null);
            return;
        }
        Zssert.checkNonNull(check.getScopeId(), ResultCode.INVALID_PARAMS, "按库区 / 库位盘点必须指定范围");
        if (check.getScopeType() == ScopeType.ZONE) {
            Zone zone = zoneMapper.selectById(check.getScopeId());
            Zssert.checkNonNull(zone, ResultCode.ENTITY_NOT_FOUND, "库区不存在");
            Zssert.check(Objects.equals(zone.getWarehouseId(), check.getWarehouseId()),
                    ResultCode.INVALID_PARAMS, "库区与盘点仓库不一致");
        } else {
            Location location = locationMapper.selectById(check.getScopeId());
            Zssert.checkNonNull(location, ResultCode.ENTITY_NOT_FOUND, "库位不存在");
            Zssert.check(Objects.equals(location.getWarehouseId(), check.getWarehouseId()),
                    ResultCode.INVALID_PARAMS, "库位与盘点仓库不一致");
        }
    }

    private boolean saveItems(StockCheck check, UpsertReq req) {
        boolean changed = false;
        if (req.getItems() != null) {
            Set<Integer> lineNos = new HashSet<>();
            req.getItems().forEach(item -> {
                Zssert.checkNonNull(item.getLineNo(), ResultCode.INVALID_PARAMS, "明细行号不能为空");
                Zssert.check(lineNos.add(item.getLineNo()), ResultCode.INVALID_PARAMS,
                        "明细行号[{}]重复", item.getLineNo());
                Zssert.checkNonNull(item.getSkuId(), ResultCode.INVALID_PARAMS, "明细 SKU 不能为空");
                fillItemSnapshot(item, check);
            });

            List<StockCheckItem> inserts = req.getItems().stream().filter(e -> e.getId() == null).toList();
            if (!inserts.isEmpty()) {
                inserts.forEach(item -> {
                    item.setActualQty(java.math.BigDecimal.ZERO);
                    item.setRecheckQty(null);
                    item.setVersion(0);
                    item.setCreator(req.getOperator().getOperatorName());
                    item.setCreatorId(req.getOperator().getOperatorId());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                stockCheckItemMapper.insert(inserts);
                changed = true;
            }

            List<StockCheckItem> updates = req.getItems().stream().filter(e -> e.getId() != null).toList();
            if (!updates.isEmpty()) {
                updates.forEach(item -> {
                    StockCheckItem db = requireItem(check.getId(), item.getId());
                    item.setActualQty(db.getActualQty());
                    item.setRecheckQty(db.getRecheckQty());
                    item.setVersion(db.getVersion());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                stockCheckItemMapper.updateById(updates);
                changed = true;
            }
        }

        if (!CollectionUtils.isEmpty(req.getRemovedItemIds())) {
            List<StockCheckItem> removing = stockCheckItemMapper.selectList(Wrappers.<StockCheckItem>lambdaQuery()
                    .in(StockCheckItem::getId, req.getRemovedItemIds())
                    .eq(StockCheckItem::getCheckId, check.getId()));
            if (!removing.isEmpty()) {
                stockCheckItemMapper.delete(Wrappers.<StockCheckItem>lambdaQuery()
                        .in(StockCheckItem::getId, removing.stream().map(StockCheckItem::getId).toList())
                        .eq(StockCheckItem::getCheckId, check.getId()));
                changed = true;
            }
        }
        return changed;
    }

    /** 明细快照只在创建 / 编辑时回填，账面数量始终不落库。 */
    private void fillItemSnapshot(StockCheckItem item, StockCheck check) {
        if (item.getLocationId() != null) {
            Location location = locationMapper.selectById(item.getLocationId());
            Zssert.checkNonNull(location, ResultCode.ENTITY_NOT_FOUND, "库位不存在");
            Zssert.check(Objects.equals(location.getWarehouseId(), check.getWarehouseId()),
                    ResultCode.INVALID_PARAMS, "库位与盘点仓库不一致");
            item.setLocationCode(location.getCode());
        }
        if (item.getLpnId() == null) {
            return;
        }
        Lpn lpn = lpnMapper.selectById(item.getLpnId());
        Zssert.checkNonNull(lpn, ResultCode.ENTITY_NOT_FOUND, "LPN 不存在");
        Zssert.check(Objects.equals(lpn.getWarehouseId(), check.getWarehouseId()),
                ResultCode.INVALID_PARAMS, "LPN 与盘点仓库不一致");
        item.setLpnCode(lpn.getCode());
        if (item.getSkuId() == null) {
            item.setSkuId(lpn.getSkuId());
            item.setSkuCode(lpn.getSkuCode());
            item.setSkuName(lpn.getSkuName());
        } else {
            Zssert.check(Objects.equals(lpn.getSkuId(), item.getSkuId()),
                    ResultCode.INVALID_PARAMS, "LPN 与明细 SKU 不一致");
            if (StringUtils.isBlank(item.getSkuCode())) {
                item.setSkuCode(lpn.getSkuCode());
            }
            if (StringUtils.isBlank(item.getSkuName())) {
                item.setSkuName(lpn.getSkuName());
            }
        }
        if (item.getLocationId() == null) {
            item.setLocationId(lpn.getLocationId());
            item.setLocationCode(lpn.getLocationCode());
        } else {
            Zssert.check(Objects.equals(lpn.getLocationId(), item.getLocationId()),
                    ResultCode.INVALID_PARAMS, "明细库位与 LPN 当前库位不一致");
        }
    }

    private StockCheckDTO requireCheck(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "盘点单 id 不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("盘点单不存在"));
    }

    /** 子表入口必须先经父单校验归属，避免跨租户越权。 */
    private StockCheckItem requireItem(Long checkId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "盘点明细 id 不能为空");
        StockCheckItem item = stockCheckItemMapper.selectOne(Wrappers.<StockCheckItem>lambdaQuery()
                .eq(StockCheckItem::getId, itemId)
                .eq(StockCheckItem::getCheckId, checkId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "盘点明细不存在");
        return item;
    }

    private void checkVersion(StockCheck check, Integer expected) {
        Zssert.checkNonNull(expected, ResultCode.INVALID_PARAMS,
                "更新盘点单必须携带version（列表/详情返回的版本号）");
        Zssert.check(Objects.equals(check.getVersion(), expected), ResultCode.INVALID_PARAMS,
                "盘点单已被他人修改，请刷新后重试");
    }

    private void assemble(List<StockCheckDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> checkIds = records.stream().map(StockCheck::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<StockCheckItem>> items = stockCheckItemMapper.selectList(
                            Wrappers.<StockCheckItem>lambdaQuery()
                                    .in(StockCheckItem::getCheckId, checkIds)
                                    .orderByAsc(StockCheckItem::getLineNo)
                                    .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(StockCheckItem::getCheckId));
            records.forEach(e -> e.setItems(items.get(e.getId()) == null ? new ArrayList<>() : items.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedRecords())) {
            Map<Long, List<StockRecord>> recordsByCheck = stockRecordMapper.selectList(
                            Wrappers.<StockRecord>lambdaQuery()
                                    .eq(StockRecord::getSourceType, SourceType.STOCK_CHECK)
                                    .in(StockRecord::getSourceId, checkIds)
                                    .orderByAsc(StockRecord::getId)
                                    .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(StockRecord::getSourceId));
            records.forEach(e -> e.setStockRecords(recordsByCheck.get(e.getId()) == null
                    ? new ArrayList<>() : recordsByCheck.get(e.getId())));
        }
    }
}
