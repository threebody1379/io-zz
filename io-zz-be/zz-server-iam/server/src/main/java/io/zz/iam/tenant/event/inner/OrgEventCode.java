package io.zz.iam.tenant.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 租户域事件码
 */
@Getter
@AllArgsConstructor
public enum OrgEventCode implements IEventCode {
    TENANT_UPSERTED("tenant-upserted", "租户变更"),
    ;

    private final String eventName;
    private final String desc;
}
