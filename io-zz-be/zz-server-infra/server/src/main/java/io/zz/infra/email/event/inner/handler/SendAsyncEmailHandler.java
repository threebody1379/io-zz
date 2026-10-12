package io.zz.infra.email.event.inner.handler;

import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.event.inner.EmailEventCode;
import io.zz.infra.email.event.inner.payload.EmailLogUpsertedPayload;
import io.zz.infra.email.service.EmailLogService;
import io.zz.infra.email.service.EmailService;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费 EMAIL_LOG_UPSERTED 事件，触发异步邮件发送。
 * 消费逻辑必须幂等（MQ 可能重复投递），真正的发送幂等由 EmailService#send 保证。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SendAsyncEmailHandler {

    private final EventConsumer eventConsumer;
    private final EmailService emailService;

    public void onEvent(Event event, EventConsumer.Context context) {
        EmailLogUpsertedPayload payload = event.normalize(EmailLogUpsertedPayload.class);
        EmailLogService.EmailLogDTO emailLog = payload.getNewValue();
        if (emailLog == null) {
            log.warn("email emailLog upserted but newValue is null. eventId = {}", event.getId());
            return;
        }
        if (emailLog.getStatus() != EmailLog.Status.PENDING
                || !EmailLog.Feature.ASYNC.isEnabled(emailLog.getFeature())) {
            return;
        }
        emailService.send(emailLog.getId());
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(EmailEventCode.EMAIL_LOG_UPSERTED, this::onEvent, "onEvent@SendAsyncEmailHandler");
    }
}
