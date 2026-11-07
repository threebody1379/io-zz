package io.zz.ecs.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.service.SkuService;
import io.zz.ecs.wms.dao.InventoryMapper;
import io.zz.ecs.wms.entity.Inventory;
import io.zz.ecs.wms.entity.StockRecord;
import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.BeanConverter;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.ecs.wms.service.StockRecordService;
import io.zz.ecs.wms.service.WarehouseService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 商品库存台账：code 唯一；(warehouseId, skuId) 唯一。
 * <p>
 * 数量一律只能经 {@link #process(ProcessReq)} 变更（内部走 applyQty 原子 SQL）；
 * upsert 只允许维护基本信息（SKU/仓库/安全库存/状态），不允许直接改数量，与 member.account 一致。
 * 并发安全由 process 入口的 {@code for update} 行锁保证，处理器内的余额校验因此可靠。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryServiceImpl extends ServiceImpl<InventoryMapper, Inventory> implements InventoryService {

    private final BeanConverter beanConverter;
    private final StockRecordService stockRecordService;
    private final ApplicationContext applicationContext;
    private final WarehouseService warehouseService;
    private final SkuService skuService;

    /**
     * 数量变更动作 -> 原子更新 SQL（{0} 为数量占位符）。
     * 不变量：totalQty = availableQty + lockedQty。
     * 充足性校验在处理器内完成（行锁已加，读到的数量即权威值），故此处无需 {@code available >= qty} 条件。
     */
    private static final Map<ApplyQtyParam.Action, String> QTY_SQL_MAPPER = Map.of(
            ApplyQtyParam.Action.PURCHASE_IN, "available_qty = available_qty + {0}, total_qty = total_qty + {0}",
            ApplyQtyParam.Action.RETURN_IN, "available_qty = available_qty + {0}, total_qty = total_qty + {0}",
            ApplyQtyParam.Action.ORDER_RESERVE, "available_qty = available_qty - {0}, locked_qty = locked_qty + {0}",
            ApplyQtyParam.Action.ORDER_RELEASE, "locked_qty = locked_qty - {0}, available_qty = available_qty + {0}",
            ApplyQtyParam.Action.ORDER_SHIP, "locked_qty = locked_qty - {0}, total_qty = total_qty - {0}",
            ApplyQtyParam.Action.ADJUST, "available_qty = available_qty + {0}, total_qty = total_qty + {0}"
    );

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Inventory inventory = req.getInventory();
        Zssert.checkNonNull(inventory, "库存记录不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(inventory.getSkuId(), "商品SKU不能为空");
        Zssert.checkNonNull(inventory.getWarehouseId(), "仓库不能为空");

        // 数量只能通过 process 变更，upsert 直接改数量一律拒绝（与 member.account 一致）
        Zssert.check(inventory.getAvailableQty() == null, ResultCode.INVALID_PARAMS, "可用数量不能直接修改，请通过「记录变动」操作");
        Zssert.check(inventory.getLockedQty() == null, ResultCode.INVALID_PARAMS, "锁定数量不能直接修改，请通过「记录变动」操作");
        Zssert.check(inventory.getTotalQty() == null, ResultCode.INVALID_PARAMS, "总数量不能直接修改，请通过「记录变动」操作");

        // 旧值：用于编码与维度保持不可变
        InventoryDTO exist = Optional.ofNullable(inventory.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (inventory.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "库存记录不存在");
        }

        if (inventory.getSafetyStock() == null) {
            inventory.setSafetyStock(BigDecimal.ZERO);
        }
        if (inventory.getStatus() == null) {
            inventory.setStatus(EnableEnum.ENABLE);
        }

        if (inventory.getId() == null) {
            // (warehouseId, skuId) 唯一校验
            Zssert.check(count(Wrappers.<Inventory>lambdaQuery()
                    .eq(Inventory::getWarehouseId, inventory.getWarehouseId())
                    .eq(Inventory::getSkuId, inventory.getSkuId())) == 0,
                    ResultCode.INVALID_PARAMS, "该仓库下此SKU库存记录已存在");
            if (inventory.getCode() != null) {
                Zssert.check(count(Wrappers.<Inventory>lambdaQuery()
                        .eq(Inventory::getCode, inventory.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "库存编码[{}]已存在", inventory.getCode());
            } else {
                inventory.setCode(IdWorker.getIdStr(Inventory.class));
            }
            // 新建台账数量恒为 0，后续只允许经 process 变更
            inventory.setAvailableQty(BigDecimal.ZERO);
            inventory.setLockedQty(BigDecimal.ZERO);
            inventory.setTotalQty(BigDecimal.ZERO);
            inventory.setCreator(req.getOperator().getOperatorName());
            inventory.setCreatorId(req.getOperator().getOperatorId());
            inventory.setModifier(req.getOperator().getOperatorName());
            inventory.setModifierId(req.getOperator().getOperatorId());
            save(inventory);
        } else {
            // 编码与维度（仓库/SKU）创建后不可变
            inventory.setCode(exist.getCode());
            inventory.setWarehouseId(exist.getWarehouseId());
            inventory.setSkuId(exist.getSkuId());
            // 数量字段已在前置校验中确认为 null，这里仅更新安全库存/状态等基本信息
            inventory.setAvailableQty(null);
            inventory.setLockedQty(null);
            inventory.setTotalQty(null);
            inventory.setModifier(req.getOperator().getOperatorName());
            inventory.setModifierId(req.getOperator().getOperatorId());
            if (MybatisPlusHelper.nonNullContent(inventory, "id", "availableQty", "lockedQty", "totalQty")) {
                updateById(inventory);
            }
        }

        InventoryDTO upserted = list(ListReq.builder().id(inventory.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .inventory(upserted)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public InventoryProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req.getAction(), "库存动作不能为空");
        Zssert.checkNonNull(req.getQty(), "变动数量不能为空");
        Zssert.isTrue(req.getAction() == InventoryProcessor.Action.ADJUST || req.getQty().signum() > 0, "变动数量必须大于0");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.check(req.getId() != null || (req.getWarehouseId() != null && req.getSkuId() != null),
                ResultCode.INVALID_PARAMS, "库存台账ID或(仓库+SKU)不能为空");
        // 业务单号是幂等去重与流水唯一键的依据：订单联动等场景务必携带（如订单号），
        // 缺失时 existsByBiz 自动跳过去重（手动调整库存等无单号场景仍可记账）。

        // 行锁加载台账：同一事务内串行执行，防止并发超卖/超锁
        List<Inventory> inventories = lambdaQuery()
                .eq(req.getId() != null, Inventory::getId, req.getId())
                .eq(req.getId() == null, Inventory::getWarehouseId, req.getWarehouseId())
                .eq(req.getId() == null, Inventory::getSkuId, req.getSkuId())
                .eq(Inventory::getStatus, EnableEnum.ENABLE)
                .last(" for update")
                .list();
        Zssert.check(inventories.size() == 1, ResultCode.ENTITY_NOT_FOUND, "库存台账不存在或已停用");
        Inventory inventory = inventories.get(0);

        // 幂等：按 (仓库+SKU) + 业务类型 + 业务单号 去重，避免 MQ 重投/重试重复入账
        Zssert.check(!stockRecordService.existsByBiz(inventory.getWarehouseId(), inventory.getSkuId(),
                        req.getBizType(), req.getBizNo()),
                ResultCode.INVALID_PARAMS, "该业务单号已存在库存变动记录");

        String transNo = IdWorker.getIdStr(StockRecord.class);
        InventoryProcessor processor = applicationContext.getBean(
                req.getAction().getBeanName(), InventoryProcessor.class);
        InventoryProcessor.ProcessContext context = InventoryProcessor.ProcessContext.builder()
                .transNo(transNo)
                .inventory(inventory)
                .action(req.getAction())
                .qty(req.getQty())
                .bizType(req.getBizType())
                .bizNo(req.getBizNo())
                .summary(req.getSummary())
                .remark(req.getRemark())
                .operator(req.getOperator())
                .build();
        context.check();
        return processor.process(context);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public List<InventoryProcessor.ProcessResult> processBatch(List<ProcessReq> reqs) {
        if (CollectionUtils.isEmpty(reqs)) {
            return List.of();
        }
        List<InventoryProcessor.ProcessResult> results = new java.util.ArrayList<>(reqs.size());
        for (ProcessReq req : reqs) {
            results.add(process(req));
        }
        return results;
    }

    @Override
    public QtyDTO applyQty(Long inventoryId, ApplyQtyParam param) {
        Zssert.checkNonNull(inventoryId, "库存台账不能为空");
        Zssert.checkNonNull(param.getAction(), "库存变更动作不能为空");
        Zssert.checkNonNull(param.getQty(), "变更数量不能为空");
        Zssert.isTrue(param.getAction() == ApplyQtyParam.Action.ADJUST || param.getQty().signum() > 0, "变更数量必须大于0");

        String sql = QTY_SQL_MAPPER.get(param.getAction());
        Zssert.checkNonNull(sql, "不支持的库存变更动作");

        Inventory exist = getById(inventoryId);
        Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "库存台账不存在");

        lambdaUpdate().eq(Inventory::getId, inventoryId)
                .setSql(sql, param.getQty())
                .update();

        Inventory fresh = getById(inventoryId);
        return QtyDTO.builder()
                .oldValue(snapshotOf(exist))
                .newValue(snapshotOf(fresh))
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void ensureInventory(Long warehouseId, Long skuId, WebOperator operator) {
        Zssert.checkNonNull(warehouseId, "仓库不能为空");
        Zssert.checkNonNull(skuId, "商品SKU不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");

        long cnt = lambdaQuery()
                .eq(Inventory::getWarehouseId, warehouseId)
                .eq(Inventory::getSkuId, skuId)
                .count();
        if (cnt > 0) {
            return;
        }

        WarehouseService.WarehouseDTO wh = warehouseService.list(WarehouseService.ListReq.builder()
                .id(warehouseId).build()).stream().findFirst().orElse(null);
        Zssert.checkNonNull(wh, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        SkuService.SkuDTO sku = skuService.list(SkuService.ListReq.builder()
                .id(skuId).build()).stream().findFirst().orElse(null);
        Zssert.checkNonNull(sku, ResultCode.ENTITY_NOT_FOUND, "商品SKU不存在");

        upsert(UpsertReq.builder()
                .inventory(Inventory.builder()
                        .warehouseId(wh.getId())
                        .warehouseName(wh.getName())
                        .orgId(wh.getOrgId())
                        .orgName(wh.getOrgName())
                        .skuId(sku.getId())
                        .skuCode(sku.getCode())
                        .skuName(sku.getName())
                        .status(EnableEnum.ENABLE)
                        .build())
                .operator(operator)
                .build());
    }

    @Override
    public IPage<InventoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Inventory> wrapper = req.toQueryWrapper();
        applyBelowSafetyStock(req, wrapper);
        IPage<Inventory> page = page(PageConverter.toMybatis(req, Inventory.class), wrapper);
        return page.convert(beanConverter::fromInventory);
    }

    @Override
    public List<InventoryDTO> list(ListReq req) {
        QueryWrapper<Inventory> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        applyBelowSafetyStock(req, wrapper);

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromInventory)
                .collect(Collectors.toList());
    }

    /**
     * 低于安全库存：available_qty < safety_stock
     */
    private void applyBelowSafetyStock(ListReq req, QueryWrapper<Inventory> wrapper) {
        if (Boolean.TRUE.equals(req.getBelowSafetyStock())) {
            wrapper.apply("available_qty < safety_stock");
        }
    }

    /**
     * 聚合统计：只读，不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Inventory.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    private static QtySnapshot snapshotOf(Inventory inventory) {
        return QtySnapshot.builder()
                .available(Objects.requireNonNullElse(inventory.getAvailableQty(), BigDecimal.ZERO))
                .locked(Objects.requireNonNullElse(inventory.getLockedQty(), BigDecimal.ZERO))
                .total(Objects.requireNonNullElse(inventory.getTotalQty(), BigDecimal.ZERO))
                .build();
    }
}
