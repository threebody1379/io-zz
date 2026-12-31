package io.zz.wms.inbound.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** WMS 入库域事件码：单据变更与状态推进（收货 / 上架进度）统一写 wms_log。 */
@Getter
@AllArgsConstructor
public enum InboundEventCode implements IEventCode {
    INBOUND_ORDER_UPSERTED("wms-inbound-order-upserted", "入库单变更"),
    INBOUND_ORDER_STATUS_CHANGED("wms-inbound-order-status-changed", "入库单状态推进"),
    ;

    private final String eventName;
    private final String desc;
}
