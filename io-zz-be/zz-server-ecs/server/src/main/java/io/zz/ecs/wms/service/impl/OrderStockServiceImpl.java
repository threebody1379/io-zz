package io.zz.ecs.wms.service.impl;

import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.service.OrderService.OrderDTO;
import io.zz.ecs.wms.entity.Inventory;
import io.zz.ecs.wms.entity.StockRecord.StockBizType;
import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.ecs.wms.service.InventoryService;
import io.zz.ecs.wms.service.OrderStockService;
import io.zz.ecs.wms.service.StockRecordService;
import io.zz.ecs.wms.service.WarehouseService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

/**
 * 订单与库存联动实现（单仓模型）。
 * <p>
 * 默认仓库解析顺序：先按下单组织(orgId)找启用仓，找不到则退化为全量首个启用仓。
 * 占用/出库/退货均经 InventoryService.process，行锁 + 幂等去重保证并发安全与可重投。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderStockServiceImpl implements OrderStockService {

    private final WarehouseService warehouseService;
    private final InventoryService inventoryService;
    private final StockRecordService stockRecordService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void handleOrderPaid(OrderDTO order) {
        WarehouseService.WarehouseDTO wh = resolveDefaultWarehouse(order.getOrgId());
        for (OrderItem item : order.getItems()) {
            if (!isPhysical(item)) {
                continue;
            }
            ensureInventory(wh, item);
            inventoryService.process(InventoryService.ProcessReq.builder()
                    .warehouseId(wh.getId())
                    .skuId(item.getSkuId())
                    .action(InventoryProcessor.Action.ORDER_RESERVE)
                    .bizType(StockBizType.ORDER_RESERVE)
                    .bizNo(order.getOrderNo())
                    .qty(BigDecimal.valueOf(item.getQuantity()))
                    .summary("下单占用")
                    .operator(WebOperator.SYS)
                    .build());
        }
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void handleOrderShipped(OrderDTO order) {
        WarehouseService.WarehouseDTO wh = resolveDefaultWarehouse(order.getOrgId());
        for (OrderItem item : order.getItems()) {
            if (!isPhysical(item)) {
                continue;
            }
            ensureInventory(wh, item);
            inventoryService.process(InventoryService.ProcessReq.builder()
                    .warehouseId(wh.getId())
                    .skuId(item.getSkuId())
                    .action(InventoryProcessor.Action.ORDER_SHIP)
                    .bizType(StockBizType.ORDER_SHIP)
                    .bizNo(order.getOrderNo())
                    .qty(BigDecimal.valueOf(item.getQuantity()))
                    .summary("发货出库")
                    .operator(WebOperator.SYS)
                    .build());
        }
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void handleOrderRefunded(OrderDTO order) {
        WarehouseService.WarehouseDTO wh = resolveDefaultWarehouse(order.getOrgId());
        for (OrderItem item : order.getItems()) {
            if (!isPhysical(item)) {
                continue;
            }
            ensureInventory(wh, item);
            // 是否已发货：有 ORDER_SHIP 流水才算真正出库，否则本次退款为「未发货仅退订」
            // （注意：事件 oldValue 是 REFUNDING 而非 SHIPPED，故以流水历史判定，不可依赖状态迁移）
            boolean shipped = stockRecordService.existsByBiz(wh.getId(), item.getSkuId(),
                    StockBizType.ORDER_SHIP, order.getOrderNo());
            InventoryProcessor.Action action = shipped ? InventoryProcessor.Action.RETURN_IN : InventoryProcessor.Action.ORDER_RELEASE;
            StockBizType bizType = shipped ? StockBizType.RETURN_IN : StockBizType.ORDER_RELEASE;
            inventoryService.process(InventoryService.ProcessReq.builder()
                    .warehouseId(wh.getId())
                    .skuId(item.getSkuId())
                    .action(action)
                    .bizType(bizType)
                    .bizNo(order.getOrderNo())
                    .qty(BigDecimal.valueOf(item.getQuantity()))
                    .summary(shipped ? "退款退货入库" : "退款释放占用")
                    .operator(WebOperator.SYS)
                    .build());
        }
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void handleOrderReleased(OrderDTO order) {
        WarehouseService.WarehouseDTO wh = resolveDefaultWarehouse(order.getOrgId());
        for (OrderItem item : order.getItems()) {
            if (!isPhysical(item)) {
                continue;
            }
            // 释放仅对"已占用且未发货"的库存有意义：不预建台账（占用失败时自然无锁定可释放）
            inventoryService.process(InventoryService.ProcessReq.builder()
                    .warehouseId(wh.getId())
                    .skuId(item.getSkuId())
                    .action(InventoryProcessor.Action.ORDER_RELEASE)
                    .bizType(StockBizType.ORDER_RELEASE)
                    .bizNo(order.getOrderNo())
                    .qty(BigDecimal.valueOf(item.getQuantity()))
                    .summary("取消/关闭释放占用")
                    .operator(WebOperator.SYS)
                    .build());
        }
    }

    /** 仅实物行占库存（权益/BENEFIT 为虚拟交付，不占实物库存） */
    private boolean isPhysical(OrderItem item) {
        return item.getItemType() == Sku.ProductType.PHYSICAL;
    }

    /** 默认仓库：按下单组织优先，退化为全量首个启用仓 */
    private WarehouseService.WarehouseDTO resolveDefaultWarehouse(Long orgId) {
        List<WarehouseService.WarehouseDTO> whs = warehouseService.list(
                WarehouseService.ListReq.builder().orgId(orgId).status(EnableEnum.ENABLE).build());
        if (CollectionUtils.isEmpty(whs)) {
            whs = warehouseService.list(WarehouseService.ListReq.builder().status(EnableEnum.ENABLE).build());
        }
        Zssert.check(!CollectionUtils.isEmpty(whs), ResultCode.INVALID_PARAMS, "未配置可用仓库，无法关联库存");
        whs.sort(Comparator.comparing(WarehouseService.WarehouseDTO::getId));
        return whs.get(0);
    }

    /** 库存台账不存在则预建（数量 0），使后续占用以「可用库存不足」语义失败而非 500 */
    private void ensureInventory(WarehouseService.WarehouseDTO wh, OrderItem item) {
        List<InventoryService.InventoryDTO> exist = inventoryService.list(InventoryService.ListReq.builder()
                .warehouseId(wh.getId())
                .skuId(item.getSkuId())
                .build());
        if (!exist.isEmpty()) {
            return;
        }
        inventoryService.upsert(InventoryService.UpsertReq.builder()
                .inventory(Inventory.builder()
                        .warehouseId(wh.getId())
                        .warehouseName(wh.getName())
                        .skuId(item.getSkuId())
                        .skuCode(item.getSkuCode())
                        .skuName(item.getProductName())
                        .orgId(wh.getOrgId())
                        .orgName(wh.getOrgName())
                        .status(EnableEnum.ENABLE)
                        .build())
                .operator(WebOperator.SYS)
                .build());
    }
}
