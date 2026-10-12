package io.zz.uc.user.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * user域事件码
 */
@Getter
@AllArgsConstructor
public enum UserEventCode implements IEventCode {
    USER_UPSERTED("user-upserted", "用户变更"),
    SESSION_UPSERTED("user-session-upserted", "用户会话变更"),
    ;

    private final String eventName;
    private final String desc;
}
