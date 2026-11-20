package io.zz.iam.account.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 账号域事件码
 */
@Getter
@AllArgsConstructor
public enum AccountEventCode implements IEventCode {
    ACCOUNT_UPSERTED("account-upserted", "账号变更"),
    SESSION_UPSERTED("account-session-upserted", "账号会话变更"),
    ;

    private final String eventName;
    private final String desc;
}
