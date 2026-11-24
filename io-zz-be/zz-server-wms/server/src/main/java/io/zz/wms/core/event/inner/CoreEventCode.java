package io.zz.wms.core.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** WMS core 域事件码：主数据变更、库存数量变更与冻结单变更。 */
@Getter
@AllArgsConstructor
public enum CoreEventCode implements IEventCode {
    WAREHOUSE_UPSERTED("wms-warehouse-upserted", "仓库变更"),
    ZONE_UPSERTED("wms-zone-upserted", "库区变更"),
    LOCATION_UPSERTED("wms-location-upserted", "库位变更"),
    STOCK_POLICY_UPSERTED("wms-stock-policy-upserted", "库存策略变更"),
    LPN_UPSERTED("wms-lpn-upserted", "LPN 变更"),
    STOCK_FREEZE_UPSERTED("wms-stock-freeze-upserted", "冻结单变更"),
    STOCK_RECORD_CREATED("wms-stock-record-created", "库存流水生成"),
    ;

    private final String eventName;
    private final String desc;
}
