package io.zz.infra.sms.event.inner.handler;

import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.event.inner.SmsEventCode;
import io.zz.infra.sms.event.inner.payload.SmsMsgUpsertedPayload;
import io.zz.infra.sms.service.SmsMsgService;
import io.zz.infra.sms.service.SmsService;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 消费 SMS_MSG_UPSERTED 事件，触发异步短信发送（仅 ASYNC 特征的消息）。
 * <p>
 * 消费逻辑必须幂等（MQ 可能重复投递），真正的发送幂等由 {@link SmsService#send} 保证：
 * 仅 PROCESSING / FAILED 状态的消息会真正提交，发送成功后状态变更，重复消费直接跳过。
 * 同步（SYNC）消息由 enqueue 内事务提交后直接发送，此处跳过，避免重复发送。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SendAsyncSmsMsgHandler {

    private final EventConsumer eventConsumer;
    private final SmsService smsService;

    public void onEvent(Event event, EventConsumer.Context context) {
        SmsMsgUpsertedPayload payload = event.normalize(SmsMsgUpsertedPayload.class);
        SmsMsgService.SmsMsgDTO msg = payload.getNewValue();
        if (msg == null) {
            log.warn("sms msg upserted but newValue is null. eventId = {}", event.getId());
            return;
        }
        // 仅异步特征的消息由事件驱动发送；同步消息由 enqueue 内同步发送，此处忽略
        if (msg.getStatus() != SmsMsg.Status.PROCESSING
                || !SmsMsg.Feature.ASYNC.isEnabled(msg.getFeature())) {
            return;
        }
        smsService.send(Set.of(msg.getId()));
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(SmsEventCode.SMS_MSG_UPSERTED, this::onEvent, "onEvent@SendAsyncSmsMsgHandler");
    }
}
