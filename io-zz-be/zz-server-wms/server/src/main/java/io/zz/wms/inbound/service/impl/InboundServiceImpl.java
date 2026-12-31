package io.zz.wms.inbound.service.impl;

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
import io.zz.wms.inbound.dao.InboundItemMapper;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundItem;
import io.zz.wms.inbound.domain.InboundOrder;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.domain.InboundOrder.InboundType;
import io.zz.wms.inbound.domain.InboundOrder.PartnerType;
import io.zz.wms.inbound.domain.InboundOrder.SourceOrderType;
import io.zz.wms.inbound.event.inner.InboundEventCode;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.BeanConverter;
import io.zz.wms.inbound.service.InboundService;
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
 * 入库单服务：单据 CRUD + 统一动作分发；状态推进由各 {@link InboundProcessor} 完成，
 * 库存数量变更统一回调 core 的 StockService，不在单据侧直接改 LPN。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InboundServiceImpl extends ServiceImpl<InboundOrderMapper, InboundOrder> implements InboundService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Set<String> NULLABLE_FIELDS = Set.of("planDate", "partnerId");
    private static final Set<InboundStatus> EDITABLE_STATUSES = Set.of(InboundStatus.CREATED, InboundStatus.ARRIVED);

    private final BeanConverter beanConverter;
    private final InboundItemMapper inboundItemMapper;
    private final StockRecordMapper stockRecordMapper;
    private final WarehouseMapper warehouseMapper;
    private final SeqnoClient seqnoClient;
    private final EventProducer eventProducer;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        InboundOrder order = req.getOrder();
        Zssert.checkNonNull(order, "入库单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(order.getInboundType(), ResultCode.INVALID_PARAMS, "入库类型不能为空");
        Zssert.checkNonNull(order.getWarehouseId(), ResultCode.INVALID_PARAMS, "目标仓库不能为空");
        if (order.getId() == null) {
            order.setSourceOrderType(Optional.ofNullable(order.getSourceOrderType()).orElse(SourceOrderType.OTHER));
            if (order.getPartnerType() == null) {
                order.setPartnerType(order.getInboundType() == InboundType.RETURN_CUSTOMER
                        ? PartnerType.CUSTOMER : PartnerType.SUPPLIER);
            }
        }
        Warehouse warehouse = warehouseMapper.selectById(order.getWarehouseId());
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        order.setWarehouseName(warehouse.getName());

        InboundStatus status = Optional.ofNullable(order.getStatus()).orElse(InboundStatus.CREATED);
        Zssert.check(EDITABLE_STATUSES.contains(status), ResultCode.INVALID_PARAMS,
                "当前状态[{}]不允许编辑入库单", status);
        order.setStatus(status);

        InboundOrderDTO exist = order.getId() == null ? null : requireOrder(order.getId());
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(order, "id", "version");
        List<String> nullFields = Optional.ofNullable(req.getUpdateNullFields()).orElse(List.of());
        boolean nullPayload = !nullFields.isEmpty();

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(order.getCode())) {
                order.setCode(seqnoClient.next(InboundOrder.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<InboundOrder>lambdaQuery()
                            .eq(InboundOrder::getCode, order.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "入库单号[{}]已存在", order.getCode());
            order.setVersion(0);
            order.setCreator(req.getOperator().getOperatorName());
            order.setCreatorId(req.getOperator().getOperatorId());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            try {
                save(order);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("入库单号[{}]已存在", order.getCode());
            }
            isChanged = true;
        } else {
            checkVersion(exist, order.getVersion());
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<InboundOrder>lambdaUpdate()
                        .eq(InboundOrder::getId, order.getId())
                        .eq(InboundOrder::getVersion, order.getVersion())
                        .set(InboundOrder::getVersion, order.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "入库单已被他人修改，请刷新后重试");
            }
            order.setVersion(null);
            order.setCode(exist.getCode());
            order.setStatus(exist.getStatus());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(order);
            if (nullPayload) {
                com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<InboundOrder> nullUpdater =
                        Wrappers.<InboundOrder>update().eq("id", order.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(InboundOrder.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        isChanged = saveItems(order, req) || isChanged;
        InboundOrderDTO upserted = requireOrder(order.getId());
        if (isChanged) {
            eventProducer.send(InboundEventCode.INBOUND_ORDER_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.INBOUND_ORDER.name())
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
    public InboundProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        InboundProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        InboundOrderDTO order = requireOrder(req.getOrderId());
        InboundProcessor processor = applicationContext.getBean(action.getProcessor());
        InboundProcessor.ProcessResult result = processor.process(InboundProcessor.ProcessContext.builder()
                .action(action)
                .order(order)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        // 处理器用异常表达失败；success=false 统一转业务异常
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    @Override
    public IPage<InboundOrderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<InboundOrderDTO> page = page(PageConverter.toMybatis(req, InboundOrder.class), req.toQueryWrapper())
                .convert(beanConverter::fromInboundOrder);
        assemble(page.getRecords(), req);
        return page;
    }

    @Override
    public List<InboundOrderDTO> list(ListReq req) {
        QueryWrapper<InboundOrder> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<InboundOrderDTO> records = list(wrapper).stream()
                .map(beanConverter::fromInboundOrder)
                .toList();
        assemble(records, req);
        return records;
    }

    /** 明细落库：新增 / 更新分两批，已存在的行必须先经父单校验归属并保留实收进度。 */
    private boolean saveItems(InboundOrder order, UpsertReq req) {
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

            List<InboundItem> inserts = req.getItems().stream().filter(e -> e.getId() == null).toList();
            if (!inserts.isEmpty()) {
                inserts.forEach(item -> {
                    item.setOrderId(order.getId());
                    item.setReceivedQty(ZERO);
                    item.setVersion(0);
                    item.setCreator(req.getOperator().getOperatorName());
                    item.setCreatorId(req.getOperator().getOperatorId());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                inboundItemMapper.insert(inserts);
                changed = true;
            }

            List<InboundItem> updates = req.getItems().stream().filter(e -> e.getId() != null).toList();
            if (!updates.isEmpty()) {
                updates.forEach(item -> {
                    InboundItem db = requireItem(order.getId(), item.getId());
                    Zssert.check(nvl(db.getReceivedQty()).compareTo(ZERO) == 0,
                            ResultCode.INVALID_PARAMS, "明细[{}]已收货，不能修改计划", db.getLineNo());
                    item.setOrderId(order.getId());
                    item.setReceivedQty(db.getReceivedQty());
                    item.setVersion(db.getVersion());
                    item.setModifier(req.getOperator().getOperatorName());
                    item.setModifierId(req.getOperator().getOperatorId());
                });
                inboundItemMapper.updateById(updates);
                changed = true;
            }
        }

        if (!CollectionUtils.isEmpty(req.getRemovedItemIds())) {
            List<InboundItem> removing = inboundItemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                    .in(InboundItem::getId, req.getRemovedItemIds())
                    .eq(InboundItem::getOrderId, order.getId()));
            removing.forEach(item -> Zssert.check(nvl(item.getReceivedQty()).compareTo(ZERO) == 0,
                    ResultCode.INVALID_PARAMS, "明细[{}]已收货，不能删除", item.getLineNo()));
            if (!removing.isEmpty()) {
                inboundItemMapper.delete(Wrappers.<InboundItem>lambdaQuery()
                        .in(InboundItem::getId, removing.stream().map(InboundItem::getId).toList())
                        .eq(InboundItem::getOrderId, order.getId()));
                changed = true;
            }
        }
        return changed;
    }

    private InboundOrderDTO requireOrder(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "入库单 id 不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("入库单不存在"));
    }

    /** 子表入口必须先经父单校验归属，避免跨租户越权。 */
    private InboundItem requireItem(Long orderId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "入库明细 id 不能为空");
        InboundItem item = inboundItemMapper.selectOne(Wrappers.<InboundItem>lambdaQuery()
                .eq(InboundItem::getId, itemId)
                .eq(InboundItem::getOrderId, orderId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "入库明细不存在");
        return item;
    }

    private void checkVersion(InboundOrder order, Integer expected) {
        Zssert.checkNonNull(expected, ResultCode.INVALID_PARAMS,
                "更新入库单必须携带version（列表/详情返回的版本号）");
        Zssert.check(Objects.equals(order.getVersion(), expected), ResultCode.INVALID_PARAMS,
                "入库单已被他人修改，请刷新后重试");
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private void assemble(List<InboundOrderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> orderIds = records.stream().map(InboundOrder::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<InboundItem>> items = inboundItemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                            .in(InboundItem::getOrderId, orderIds)
                            .orderByAsc(InboundItem::getLineNo)
                            .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(InboundItem::getOrderId));
            records.forEach(e -> e.setItems(items.get(e.getId()) == null ? new ArrayList<>() : items.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedRecords())) {
            Map<Long, List<StockRecord>> recordsByOrder = stockRecordMapper.selectList(Wrappers.<StockRecord>lambdaQuery()
                            .eq(StockRecord::getSourceType, SourceType.INBOUND)
                            .in(StockRecord::getSourceId, orderIds)
                            .orderByAsc(StockRecord::getId)
                            .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(StockRecord::getSourceId));
            records.forEach(e -> e.setStockRecords(recordsByOrder.get(e.getId()) == null
                    ? new ArrayList<>() : recordsByOrder.get(e.getId())));
        }
    }
}
