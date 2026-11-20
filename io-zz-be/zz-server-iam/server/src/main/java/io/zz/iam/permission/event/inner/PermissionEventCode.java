package io.zz.iam.permission.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * permission域事件码
 */
@Getter
@AllArgsConstructor
public enum PermissionEventCode implements IEventCode {
    RESOURCE_UPSERTED("resource-upserted", "资源变更"),
    ROLE_UPSERTED("role-upserted", "角色变更"),
    ;

    private final String eventName;
    private final String desc;
}
