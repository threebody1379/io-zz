package io.zz.sns.external.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * SNS 账号内部事件码。
 */
@Getter
@AllArgsConstructor
public enum AccountEventCode implements IEventCode {
    ACCOUNT_UPSERTED("account-upserted", "SNS账号变更"),
    ;

    private final String eventName;
    private final String desc;
}
