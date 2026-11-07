package io.zz.ecs.wms.service;

import io.zz.ecs.order.service.OrderService.OrderDTO;

/**
 * 订单与库存的联动门面：将订单状态迁移映射为库存动作。
 * <p>
 * - 支付成功(PAID)    -> ORDER_RESERVE 占用（可用 → 锁定）
 * - 发货(SHIPPED)     -> ORDER_SHIP 出库（锁定 → 扣减）
 * - 退款完成(REFUNDED) -> RETURN_IN 退货入库（可用 +）
 * <p>
 * 仅实物(PHYSICAL)行参与；单仓模型下按下单组织的默认仓库解析库存。
 * 幂等由 InventoryService.process 按 (仓库+SKU+业务类型+订单号) 去重保证。
 */
public interface OrderStockService {
    void handleOrderPaid(OrderDTO order);

    void handleOrderShipped(OrderDTO order);

    void handleOrderRefunded(OrderDTO order);
}
