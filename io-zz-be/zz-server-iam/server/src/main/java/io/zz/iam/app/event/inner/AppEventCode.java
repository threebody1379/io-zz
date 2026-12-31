package io.zz.iam.app.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * app域事件码
 */
@Getter
@AllArgsConstructor
public enum AppEventCode implements IEventCode {
    APP_UPSERTED("app-upserted", "应用变更"),
    ;

    private final String eventName;
    private final String desc;
}
