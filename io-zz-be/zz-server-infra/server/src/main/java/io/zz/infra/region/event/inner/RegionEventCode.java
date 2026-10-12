package io.zz.infra.region.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * region域事件码
 */
@Getter
@AllArgsConstructor
public enum RegionEventCode implements IEventCode {
    REGION_UPSERTED("region-upserted", "行政区划变更"),
    ;

    private final String eventName;
    private final String desc;
}
