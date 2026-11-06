package io.zz.ecs.tms.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 运输管理域事件码。事件名小写中划线，常量名大写下划线 + 语义后缀。
 */
@Getter
@AllArgsConstructor
public enum TmsEventCode implements IEventCode {
    TMS_EXPRESS_ORDER_UPSERTED("tms-express-order-upserted", "物流单变更"),
    ;

    private final String eventName;
    private final String desc;
}
