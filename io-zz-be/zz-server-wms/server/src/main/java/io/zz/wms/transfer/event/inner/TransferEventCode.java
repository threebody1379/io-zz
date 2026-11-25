package io.zz.wms.transfer.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** WMS 调拨域事件码：单据变更与状态推进统一写 wms_log。 */
@Getter
@AllArgsConstructor
public enum TransferEventCode implements IEventCode {
    TRANSFER_ORDER_UPSERTED("wms-transfer-order-upserted", "调拨单变更"),
    TRANSFER_ORDER_STATUS_CHANGED("wms-transfer-order-status-changed", "调拨单状态推进"),
    ;

    private final String eventName;
    private final String desc;
}
