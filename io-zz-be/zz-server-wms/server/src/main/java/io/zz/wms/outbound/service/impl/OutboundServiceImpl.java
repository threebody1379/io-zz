package io.zz.wms.outbound.service.impl;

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
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.outbound.dao.CheckTaskMapper;
import io.zz.wms.outbound.dao.OutboundItemMapper;
import io.zz.wms.outbound.dao.OutboundOrderMapper;
import io.zz.wms.outbound.dao.PickTaskMapper;
import io.zz.wms.outbound.domain.CheckTask;
import io.zz.wms.outbound.domain.OutboundItem;
import io.zz.wms.outbound.domain.OutboundOrder;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundType;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.event.inner.OutboundEventCode;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.BeanConverter;
import io.zz.wms.outbound.service.OutboundService;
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
 * 出库单服务：单据 CRUD + 统一动作分发；状态推进由各 {@link OutboundProcessor} 完成，
 * 库存数量变更统一回调 core 的 StockService，不在单据侧直接改 LPN。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboundServiceImpl extends ServiceImpl<OutboundOrderMapper, OutboundOrder> implements OutboundService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Set<String> NULLABLE_FIELDS = Set.of("planDate", "receiverId", "waveId");
    private static final Set<String> RECEIVER_TYPES = Set.of("CUSTOMER", "DEPARTMENT", "WAREHOUSE");
    private static final Set<OutboundStatus> EDITABLE_STATUSES = Set.of(OutboundStatus.CREATED);

    private final BeanConverter beanConverter;
    private final OutboundItemMapper outboundItemMapper;
    private final PickTaskMapper pickTaskMapper;
    private final CheckTaskMapper checkTaskMapper;
    private final StockRecordMapper stockRecordMapper;
    private final WarehouseMapper warehouseMapper;
    private final SeqnoClient seqnoClient;
    private final EventProducer eventProducer;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        OutboundOrder order = req.getOrder();
        Zssert.checkNonNull(order, "出库单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(order.getOutboundType(), ResultCode.INVALID_PARAMS, "出库类型不能为空");
        Zssert.checkNonNull(order.getWarehouseId(), ResultCode.INVALID_PARAMS, "出库仓库不能为空");
        if (order.getId() == null && StringUtils.isBlank(order.getReceiverType())) {
            order.setReceiverType(order.getOutboundType() == OutboundType.MATERIAL ? "DEPARTMENT" : "CUSTOMER");
        }
        if (StringUtils.isNotBlank(order.getReceiverType())) {
            Zssert.check(RECEIVER_TYPES.contains(order.getReceiverType()), ResultCode.INVALID_PARAMS,
                    "收货方类型[{}]不支持", order.getReceiverType());
        }
        Warehouse warehouse = warehouseMapper.selectById(order.getWarehouseId());
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        order.setWarehouseName(warehouse.getName());

        OutboundStatus status = Optional.ofNullable(order.getStatus()).orElse(OutboundStatus.CREATED);
        Zssert.check(EDITABLE_STATUSES.contains(status), ResultCode.INVALID_PARAMS,
                "当前状态[{}]不允许编辑出库单", status);
        order.setStatus(status);

        OutboundOrderDTO exist = order.getId() == null ? null : requireOrder(order.getId());
        if (exist != null) {
            Zssert.check(EDITABLE_STATUSES.contains(exist.getStatus()), ResultCode.INVALID_PARAMS,
                    "当前状态[{}]不允许编辑出库单", exist.getStatus());
        }
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(order, "id", "version");
        List<String> nullFields = Optional.ofNullable(req.getUpdateNullFields()).orElse(List.of());
        boolean nullPayload = !nullFields.isEmpty();

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(order.getCode())) {
                order.setCode(seqnoClient.next(OutboundOrder.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<OutboundOrder>lambdaQuery()
                            .eq(OutboundOrder::getCode, order.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "出库单号[{}]已存在", order.getCode());
            order.setVersion(0);
            order.setCreator(req.getOperator().getOperatorName());
            order.setCreatorId(req.getOperator().getOperatorId());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            try {
                save(order);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("出库单号[{}]已存在", order.getCode());
            }
            isChanged = true;
        } else {
            checkVersion(exist, order.getVersion());
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<OutboundOrder>lambdaUpdate()
                        .eq(OutboundOrder::getId, order.getId())
                        .eq(OutboundOrder::getVersion, order.getVersion())
                        .set(OutboundOrder::getVersion, order.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "出库单已被他人修改，请刷新后重试");
            }
            order.setVersion(null);
            order.setCode(exist.getCode());
            order.setStatus(exist.getStatus());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(order);
            if (nullPayload) {
                UpdateWrapper<OutboundOrder> nullUpdater =
                        Wrappers.<OutboundOrder>update().eq("id", order.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(OutboundOrder.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        isChanged = saveItems(order, req) || isChanged;
        OutboundOrderDTO upserted = requireOrder(order.getId());
        if (isChanged) {
            eventProducer.send(OutboundEventCode.OUTBOUND_ORDER_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.OUTBOUND_ORDER.name())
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
    public OutboundProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        OutboundProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        OutboundOrderDTO order = requireOrder(req.getOrderId());
        OutboundProcessor processor = applicationContext.getBean(action.getProcessor());
        OutboundProcessor.ProcessResult result = processor.process(OutboundProcessor.ProcessContext.builder()
                .action(action)
                .order(order)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    @Override
    public IPage<OutboundOrderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<OutboundOrderDTO> page = page(PageConverter.toMybatis(req, OutboundOrder.class), req.toQueryWrapper())
                .convert(beanConverter::fromOutboundOrder);
        assemble(page.getRecords(), req);
        return page;
    }

    @Override
    public List<OutboundOrderDTO> list(ListReq req) {
        QueryWrapper<OutboundOrder> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<OutboundOrderDTO> records = list(wrapper).stream()
                .map(beanConverter::fromOutboundOrder)
                .toList();
        assemble(records, req);
        return records;
    }

    /** 明细落库：新增 / 更新分两批，已拣货的行不能改计划或删除。 */
    private boolean saveItems(OutboundOrder order, UpsertReq req) {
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

            List<OutboundItem> inserts = req.getItems().stream().filter(e -> e.getId() == null).toList();
            if (!inserts.isEmpty()) {
                inserts.forEach(item -> {
                    item.setOrderId(order.getId());
                    item.setPickedQty(ZERO);
                    item.setCheckedQty(ZERO);
                    item.setVersion(0);
                    item.setCreator(req.getOperator().getOperatorName());
                    item.setCreatorId(req.getOperator().getOperatorId());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                outboundItemMapper.insert(inserts);
                changed = true;
            }

            List<OutboundItem> updates = req.getItems().stream().filter(e -> e.getId() != null).toList();
            if (!updates.isEmpty()) {
                updates.forEach(item -> {
                    OutboundItem db = requireItem(order.getId(), item.getId());
                    Zssert.check(nvl(db.getPickedQty()).compareTo(ZERO) == 0
                                    && nvl(db.getCheckedQty()).compareTo(ZERO) == 0,
                            ResultCode.INVALID_PARAMS, "明细[{}]已拣货 / 复核，不能修改计划", db.getLineNo());
                    item.setOrderId(order.getId());
                    item.setPickedQty(db.getPickedQty());
                    item.setCheckedQty(db.getCheckedQty());
                    item.setVersion(db.getVersion());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                outboundItemMapper.updateById(updates);
                changed = true;
            }
        }

        if (!CollectionUtils.isEmpty(req.getRemovedItemIds())) {
            List<OutboundItem> removing = outboundItemMapper.selectList(Wrappers.<OutboundItem>lambdaQuery()
                    .in(OutboundItem::getId, req.getRemovedItemIds())
                    .eq(OutboundItem::getOrderId, order.getId()));
            removing.forEach(item -> Zssert.check(nvl(item.getPickedQty()).compareTo(ZERO) == 0
                            && nvl(item.getCheckedQty()).compareTo(ZERO) == 0,
                    ResultCode.INVALID_PARAMS, "明细[{}]已拣货 / 复核，不能删除", item.getLineNo()));
            if (!removing.isEmpty()) {
                outboundItemMapper.delete(Wrappers.<OutboundItem>lambdaQuery()
                        .in(OutboundItem::getId, removing.stream().map(OutboundItem::getId).toList())
                        .eq(OutboundItem::getOrderId, order.getId()));
                changed = true;
            }
        }
        return changed;
    }

    private OutboundOrderDTO requireOrder(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "出库单 id 不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("出库单不存在"));
    }

    /** 子表入口必须先经父单校验归属，避免跨租户越权。 */
    private OutboundItem requireItem(Long orderId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "出库明细 id 不能为空");
        OutboundItem item = outboundItemMapper.selectOne(Wrappers.<OutboundItem>lambdaQuery()
                .eq(OutboundItem::getId, itemId)
                .eq(OutboundItem::getOrderId, orderId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "出库明细不存在");
        return item;
    }

    private void checkVersion(OutboundOrder order, Integer expected) {
        Zssert.checkNonNull(expected, ResultCode.INVALID_PARAMS,
                "更新出库单必须携带version（列表/详情返回的版本号）");
        Zssert.check(Objects.equals(order.getVersion(), expected), ResultCode.INVALID_PARAMS,
                "出库单已被他人修改，请刷新后重试");
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private void assemble(List<OutboundOrderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> orderIds = records.stream().map(OutboundOrder::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<OutboundItem>> items = outboundItemMapper.selectList(Wrappers.<OutboundItem>lambdaQuery()
                            .in(OutboundItem::getOrderId, orderIds)
                            .orderByAsc(OutboundItem::getLineNo)
                            .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(OutboundItem::getOrderId));
            records.forEach(e -> e.setItems(items.get(e.getId()) == null ? new ArrayList<>() : items.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedPickTasks())) {
            Map<Long, List<PickTask>> tasks = pickTaskMapper.selectList(Wrappers.<PickTask>lambdaQuery()
                            .in(PickTask::getOutboundOrderId, orderIds)
                            .orderByAsc(PickTask::getId)
                            .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(PickTask::getOutboundOrderId));
            records.forEach(e -> e.setPickTasks(tasks.get(e.getId()) == null ? new ArrayList<>() : tasks.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedCheckTasks())) {
            Map<Long, List<CheckTask>> tasks = checkTaskMapper.selectList(Wrappers.<CheckTask>lambdaQuery()
                            .in(CheckTask::getOutboundOrderId, orderIds)
                            .orderByAsc(CheckTask::getId)
                            .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(CheckTask::getOutboundOrderId));
            records.forEach(e -> e.setCheckTasks(tasks.get(e.getId()) == null ? new ArrayList<>() : tasks.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedRecords())) {
            Map<Long, List<StockRecord>> recordsByOrder = stockRecordMapper.selectList(Wrappers.<StockRecord>lambdaQuery()
                            .eq(StockRecord::getSourceType, SourceType.OUTBOUND)
                            .in(StockRecord::getSourceId, orderIds)
                            .orderByAsc(StockRecord::getId)
                            .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(StockRecord::getSourceId));
            records.forEach(e -> e.setStockRecords(recordsByOrder.get(e.getId()) == null
                    ? new ArrayList<>() : recordsByOrder.get(e.getId())));
        }
    }
}
