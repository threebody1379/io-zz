package io.zz.ecs.wms.service;

import io.zz.ecs.wms.entity.Inventory;
import io.zz.ecs.wms.entity.StockRecord;
import io.zz.ecs.wms.entity.Warehouse;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * WMS 统一的对象转换器。
 * <p>
 * 必须禁用 builder 模式（DTO 带 @SuperBuilder，MapStruct 1.6 默认探测 builder 会静默跳过字段）。
 * implementationName 指定唯一实现类名，避免与同应用内其它 BeanConverter 的 MapStruct 实现类冲突。
 */
@Mapper(componentModel = "spring", implementationName = "WmsBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    InventoryService.InventoryDTO fromInventory(Inventory inventory);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    WarehouseService.WarehouseDTO fromWarehouse(Warehouse warehouse);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    StockRecordService.StockRecordDTO fromStockRecord(StockRecord stockRecord);
}
