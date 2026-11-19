package io.zz.mdm.org.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 组织架构主数据域内部事件码：组织与岗位变更。 */
@Getter
@AllArgsConstructor
public enum OrgEventCode implements IEventCode {
    ORG_UPSERTED("mdm-org-upserted", "组织变更"),
    POST_UPSERTED("mdm-post-upserted", "岗位变更"),
    ;

    private final String eventName;
    private final String desc;
}
