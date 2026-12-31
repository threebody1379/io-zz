package io.zz.wms.outbound.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** WMS 出库域事件码：单据变更与状态推进（分配 / 拣货 / 复核 / 发货）统一写 wms_log。 */
@Getter
@AllArgsConstructor
public enum OutboundEventCode implements IEventCode {
    OUTBOUND_ORDER_UPSERTED("wms-outbound-order-upserted", "出库单变更"),
    OUTBOUND_ORDER_STATUS_CHANGED("wms-outbound-order-status-changed", "出库单状态推进"),
    ;

    private final String eventName;
    private final String desc;
}
