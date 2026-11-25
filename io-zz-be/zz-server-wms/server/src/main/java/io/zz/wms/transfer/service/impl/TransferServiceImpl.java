package io.zz.wms.transfer.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.transfer.dao.TransferItemMapper;
import io.zz.wms.transfer.dao.TransferOrderMapper;
import io.zz.wms.transfer.domain.TransferItem;
import io.zz.wms.transfer.domain.TransferOrder;
import io.zz.wms.transfer.domain.TransferOrder.TransferStatus;
import io.zz.wms.transfer.domain.TransferOrder.TransferType;
import io.zz.wms.transfer.event.inner.TransferEventCode;
import io.zz.wms.transfer.processor.TransferProcessor;
import io.zz.wms.transfer.service.BeanConverter;
import io.zz.wms.transfer.service.TransferService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 调拨单服务：头表与计划明细 CRUD + 统一动作分发；状态推进由各 {@link TransferProcessor} 完成。
 * 库存数量变更统一回调 core 的 StockService，不在单据侧直接改 LPN。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferServiceImpl extends ServiceImpl<TransferOrderMapper, TransferOrder> implements TransferService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Set<String> NULLABLE_FIELDS = Set.of("planDate", "sourceOrderNo");
    private static final Set<TransferStatus> EDITABLE_STATUSES = Set.of(TransferStatus.CREATED);

    private final BeanConverter beanConverter;
    private final TransferItemMapper transferItemMapper;
    private final StockRecordMapper stockRecordMapper;
    private final WarehouseMapper warehouseMapper;
    private final SeqnoClient seqnoClient;
    private final EventProducer eventProducer;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        TransferOrder order = req.getOrder();
        Zssert.checkNonNull(order, "调拨单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(order.getFromWarehouseId(), ResultCode.INVALID_PARAMS, "调出仓不能为空");
        Zssert.checkNonNull(order.getToWarehouseId(), ResultCode.INVALID_PARAMS, "调入仓不能为空");
        Zssert.check(!Objects.equals(order.getFromWarehouseId(), order.getToWarehouseId()),
                ResultCode.INVALID_PARAMS, "调出仓与调入仓不能相同");
        if (order.getId() == null) {
            order.setTransferType(Optional.ofNullable(order.getTransferType()).orElse(TransferType.INTER_WAREHOUSE));
        }
        Warehouse from = requireWarehouse(order.getFromWarehouseId(), "调出仓");
        Warehouse to = requireWarehouse(order.getToWarehouseId(), "调入仓");
        order.setFromWarehouseName(from.getName());
        order.setToWarehouseName(to.getName());

        TransferStatus status = Optional.ofNullable(order.getStatus()).orElse(TransferStatus.CREATED);
        Zssert.check(EDITABLE_STATUSES.contains(status), ResultCode.INVALID_PARAMS,
                "当前状态[{}]不允许编辑调拨单", status);
        order.setStatus(status);

        TransferOrderDTO exist = order.getId() == null ? null : requireOrder(order.getId());
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(order, "id", "version");
        List<String> nullFields = Optional.ofNullable(req.getUpdateNullFields()).orElse(List.of());
        boolean nullPayload = !nullFields.isEmpty();

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(order.getCode())) {
                order.setCode(seqnoClient.next(TransferOrder.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<TransferOrder>lambdaQuery()
                            .eq(TransferOrder::getCode, order.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "调拨单号[{}]已存在", order.getCode());
            order.setVersion(0);
            order.setCreator(req.getOperator().getOperatorName());
            order.setCreatorId(req.getOperator().getOperatorId());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            try {
                save(order);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("调拨单号[{}]已存在", order.getCode());
            }
            isChanged = true;
        } else {
            checkVersion(exist, order.getVersion());
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<TransferOrder>lambdaUpdate()
                        .eq(TransferOrder::getId, order.getId())
                        .eq(TransferOrder::getVersion, order.getVersion())
                        .set(TransferOrder::getVersion, order.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "调拨单已被他人修改，请刷新后重试");
            }
            order.setVersion(null);
            order.setCode(exist.getCode());
            order.setStatus(exist.getStatus());
            order.setTransferType(exist.getTransferType());
            order.setShipTime(exist.getShipTime());
            order.setReceiveTime(exist.getReceiveTime());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(order);
            if (nullPayload) {
                com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<TransferOrder> nullUpdater =
                        Wrappers.<TransferOrder>update().eq("id", order.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(TransferOrder.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        isChanged = saveItems(order, req) || isChanged;
        TransferOrderDTO upserted = requireOrder(order.getId());
        if (isChanged) {
            eventProducer.send(TransferEventCode.TRANSFER_ORDER_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.TRANSFER_ORDER.name())
                    .refId(upserted.getId())
                    .newValue(upserted)
                    .oldValue(exist)
                    .operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().order(upserted).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public TransferProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        TransferProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        TransferOrderDTO order = requireOrder(req.getOrderId());
        TransferProcessor processor = applicationContext.getBean(action.getProcessor());
        TransferProcessor.ProcessResult result = processor.process(TransferProcessor.ProcessContext.builder()
                .action(action)
                .order(order)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    @Override
    public IPage<TransferOrderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<TransferOrderDTO> page = page(PageConverter.toMybatis(req, TransferOrder.class), req.toQueryWrapper())
                .convert(beanConverter::fromTransferOrder);
        assemble(page.getRecords(), req);
        return page;
    }

    @Override
    public List<TransferOrderDTO> list(ListReq req) {
        QueryWrapper<TransferOrder> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<TransferOrderDTO> records = list(wrapper).stream()
                .map(beanConverter::fromTransferOrder)
                .toList();
        assemble(records, req);
        return records;
    }

    /** 明细落库：新增 / 更新分两批，已存在的行必须先经父单校验归属并保留作业进度。 */
    private boolean saveItems(TransferOrder order, UpsertReq req) {
        boolean changed = false;
        if (req.getItems() != null) {
            Set<Integer> lineNos = new HashSet<>();
            req.getItems().forEach(item -> {
                Zssert.checkNonNull(item.getLineNo(), ResultCode.INVALID_PARAMS, "明细行号不能为空");
                Zssert.check(lineNos.add(item.getLineNo()), ResultCode.INVALID_PARAMS, "明细行号[{}]重复", item.getLineNo());
                Zssert.checkNonNull(item.getSkuId(), ResultCode.INVALID_PARAMS, "明细 SKU 不能为空");
                Zssert.check(item.getPlanQty() != null && item.getPlanQty().compareTo(ZERO) > 0,
                        ResultCode.INVALID_PARAMS, "明细计划数量必须大于 0");
            });

            List<TransferItem> inserts = req.getItems().stream().filter(e -> e.getId() == null).toList();
            if (!inserts.isEmpty()) {
                inserts.forEach(item -> {
                    item.setOrderId(order.getId());
                    item.setShippedQty(ZERO);
                    item.setReceivedQty(ZERO);
                    item.setVersion(0);
                    item.setCreator(req.getOperator().getOperatorName());
                    item.setCreatorId(req.getOperator().getOperatorId());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                transferItemMapper.insert(inserts);
                changed = true;
            }

            List<TransferItem> updates = req.getItems().stream().filter(e -> e.getId() != null).toList();
            if (!updates.isEmpty()) {
                updates.forEach(item -> {
                    TransferItem db = requireItem(order.getId(), item.getId());
                    Zssert.check(nvl(db.getShippedQty()).compareTo(ZERO) == 0
                                    && nvl(db.getReceivedQty()).compareTo(ZERO) == 0,
                            ResultCode.INVALID_PARAMS, "明细[{}]已发运 / 收货，不能修改计划", db.getLineNo());
                    item.setOrderId(order.getId());
                    item.setShippedQty(db.getShippedQty());
                    item.setReceivedQty(db.getReceivedQty());
                    item.setVersion(db.getVersion());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                transferItemMapper.updateById(updates);
                changed = true;
            }
        }

        if (!CollectionUtils.isEmpty(req.getRemovedItemIds())) {
            List<TransferItem> removing = transferItemMapper.selectList(Wrappers.<TransferItem>lambdaQuery()
                    .in(TransferItem::getId, req.getRemovedItemIds())
                    .eq(TransferItem::getOrderId, order.getId()));
            removing.forEach(item -> Zssert.check(nvl(item.getShippedQty()).compareTo(ZERO) == 0
                            && nvl(item.getReceivedQty()).compareTo(ZERO) == 0,
                    ResultCode.INVALID_PARAMS, "明细[{}]已发运 / 收货，不能删除", item.getLineNo()));
            if (!removing.isEmpty()) {
                transferItemMapper.delete(Wrappers.<TransferItem>lambdaQuery()
                        .in(TransferItem::getId, removing.stream().map(TransferItem::getId).toList())
                        .eq(TransferItem::getOrderId, order.getId()));
                changed = true;
            }
        }
        return changed;
    }

    private Warehouse requireWarehouse(Long id, String label) {
        Warehouse warehouse = warehouseMapper.selectById(id);
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "{}不存在", label);
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "{}已停用", label);
        return warehouse;
    }

    private TransferOrderDTO requireOrder(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "调拨单 id 不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("调拨单不存在"));
    }

    /** 子表入口必须先经父单校验归属，避免跨租户越权。 */
    private TransferItem requireItem(Long orderId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "调拨明细 id 不能为空");
        TransferItem item = transferItemMapper.selectOne(Wrappers.<TransferItem>lambdaQuery()
                .eq(TransferItem::getId, itemId)
                .eq(TransferItem::getOrderId, orderId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "调拨明细不存在");
        return item;
    }

    private void checkVersion(TransferOrder order, Integer expected) {
        Zssert.checkNonNull(expected, ResultCode.INVALID_PARAMS,
                "更新调拨单必须携带version（列表/详情返回的版本号）");
        Zssert.check(Objects.equals(order.getVersion(), expected), ResultCode.INVALID_PARAMS,
                "调拨单已被他人修改，请刷新后重试");
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private void assemble(List<TransferOrderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> orderIds = records.stream().map(TransferOrder::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<TransferItem>> items = transferItemMapper.selectList(Wrappers.<TransferItem>lambdaQuery()
                            .in(TransferItem::getOrderId, orderIds)
                            .orderByAsc(TransferItem::getLineNo)
                            .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(TransferItem::getOrderId));
            records.forEach(e -> e.setItems(items.get(e.getId()) == null ? new ArrayList<>() : items.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedRecords())) {
            Map<Long, List<StockRecord>> recordsByOrder = stockRecordMapper.selectList(
                            Wrappers.<StockRecord>lambdaQuery()
                                    .eq(StockRecord::getSourceType, SourceType.TRANSFER)
                                    .in(StockRecord::getSourceId, orderIds)
                                    .orderByAsc(StockRecord::getId)
                                    .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(StockRecord::getSourceId));
            records.forEach(e -> e.setStockRecords(recordsByOrder.get(e.getId()) == null
                    ? new ArrayList<>() : recordsByOrder.get(e.getId())));
        }
    }
}
