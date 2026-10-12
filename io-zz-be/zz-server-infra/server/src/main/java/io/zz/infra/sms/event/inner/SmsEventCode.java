package io.zz.infra.sms.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum SmsEventCode implements IEventCode {
    SMS_MSG_UPSERTED("sms-msg-upserted", "短信消息变更"),
    ;

    private final String eventName;
    private final String desc;
}
