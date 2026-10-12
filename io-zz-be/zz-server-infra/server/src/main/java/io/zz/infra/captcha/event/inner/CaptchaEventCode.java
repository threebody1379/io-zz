package io.zz.infra.captcha.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * captcha域事件码。
 * 事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 */
@Getter
@AllArgsConstructor
public enum CaptchaEventCode implements IEventCode {
    CAPTCHA_RULE_UPSERTED("captcha-rule-upserted", "验证码规则变更"),
    CAPTCHA_UPSERTED("captcha-upserted", "验证码记录变更"),
    ;

    private final String eventName;
    private final String desc;
}
