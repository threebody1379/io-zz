package io.zz.wms.stocktake.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** WMS 盘点域事件码：创建 / 编辑 / 状态推进统一写 wms_log。 */
@Getter
@AllArgsConstructor
public enum StockCheckEventCode implements IEventCode {
    STOCK_CHECK_UPSERTED("wms-stock-check-upserted", "盘点单变更"),
    ;

    private final String eventName;
    private final String desc;
}
