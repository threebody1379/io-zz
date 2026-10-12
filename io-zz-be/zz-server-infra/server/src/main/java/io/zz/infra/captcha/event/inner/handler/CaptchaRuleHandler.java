package io.zz.infra.captcha.event.inner.handler;

import io.zz.infra.captcha.event.inner.CaptchaEventCode;
import io.zz.infra.captcha.event.inner.payload.CaptchaRuleUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 验证码规则变更处理器（占位：规则变更影响发送策略，后续可在此挂缓存刷新等逻辑）。
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onCaptchaRuleEvent@CaptchaRuleHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CaptchaRuleHandler {
    private final EventConsumer eventConsumer;

    public void onCaptchaRuleEvent(Event event, EventConsumer.Context context) {
        CaptchaRuleUpsertedPayload payload = event.normalize(CaptchaRuleUpsertedPayload.class);
        log.info("captcha rule upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(CaptchaEventCode.CAPTCHA_RULE_UPSERTED, this::onCaptchaRuleEvent, "onCaptchaRuleEvent@CaptchaRuleHandler");
    }
}
