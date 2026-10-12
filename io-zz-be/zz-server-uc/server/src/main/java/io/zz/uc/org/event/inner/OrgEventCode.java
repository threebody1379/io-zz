package io.zz.uc.org.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * org域事件码
 */
@Getter
@AllArgsConstructor
public enum OrgEventCode implements IEventCode {
    ORG_UPSERTED("org-upserted", "组织变更"),
    POST_UPSERTED("post-upserted", "岗位变更"),
    TENANT_UPSERTED("tenant-upserted", "租户变更"),
    ;

    private final String eventName;
    private final String desc;
}
