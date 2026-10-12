package io.zz.infra.captcha.event.inner.handler;

import io.zz.infra.captcha.event.inner.CaptchaEventCode;
import io.zz.infra.captcha.event.inner.payload.CaptchaUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 验证码记录变更处理器（占位：后续可在此挂异步过期/通知等逻辑）。
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onCaptchaEvent@CaptchaHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CaptchaHandler {
    private final EventConsumer eventConsumer;

    public void onCaptchaEvent(Event event, EventConsumer.Context context) {
        CaptchaUpsertedPayload payload = event.normalize(CaptchaUpsertedPayload.class);
        log.info("captcha upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(CaptchaEventCode.CAPTCHA_UPSERTED, this::onCaptchaEvent, "onCaptchaEvent@CaptchaHandler");
    }
}
