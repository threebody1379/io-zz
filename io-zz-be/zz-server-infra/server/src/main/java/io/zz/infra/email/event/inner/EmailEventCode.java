package io.zz.infra.email.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum EmailEventCode implements IEventCode {
    EMAIL_LOG_UPSERTED("email-log-upserted", "邮件日志变更"),
    ;

    private final String eventName;
    private final String desc;
}
