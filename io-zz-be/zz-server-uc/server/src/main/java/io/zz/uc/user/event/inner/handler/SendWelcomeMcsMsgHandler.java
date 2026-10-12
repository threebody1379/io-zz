package io.zz.uc.user.event.inner.handler;

import com.google.common.base.Strings;
import io.zz.infra.mcs.api.McsMsgApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.uc.user.event.inner.UserEventCode;
import io.zz.uc.user.event.inner.payload.UserUpsertedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class SendWelcomeMcsMsgHandler {
    private static final String CODE = "uc.user.welcome.mcs.rule";
    private final EventConsumer eventConsumer;
    private final ConfigClient configClient;
    private final McsMsgApi mcsMsgApi;

    public void onUserEvent(Event event, EventConsumer.Context context) {
        UserUpsertedPayload payload = event.normalize(UserUpsertedPayload.class);
        if (payload.getOldValue() != null) {
            return;
        }
        String ruleCode = configClient.getConfig(CODE, String.class);
        if (Strings.isNullOrEmpty(ruleCode)) {
            return;
        }
        Long id = payload.getNewValue().getId();
        mcsMsgApi.send(McsMsgApi.SendReq.builder()
                .ruleCode(ruleCode)
                .userId(id)
                .params(Map.of("nickName", payload.getNewValue().getNickName()))
                .bizType("USER")
                .bizNo(id.toString())
                .build());

    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(UserEventCode.USER_UPSERTED, this::onUserEvent, "onUserEvent@UserHandler");
    }
}
