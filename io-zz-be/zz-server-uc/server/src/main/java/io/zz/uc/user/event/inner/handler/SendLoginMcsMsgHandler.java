package io.zz.uc.user.event.inner.handler;

import com.google.common.base.Strings;
import io.zz.infra.mcs.api.McsMsgApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.utils.DateTimeUtils;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.uc.user.event.inner.UserEventCode;
import io.zz.uc.user.event.inner.payload.SessionUpsertedPayload;
import io.zz.uc.user.service.UserService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class SendLoginMcsMsgHandler {
    private static final String CODE = "uc.user.login.welcome.mcs.rule";
    private final EventConsumer eventConsumer;
    private final ConfigClient configClient;
    private final McsMsgApi mcsMsgApi;
    private final UserService userService;

    public void onSessionEvent(Event event, EventConsumer.Context context) {
        SessionUpsertedPayload payload = event.normalize(SessionUpsertedPayload.class);
        if (payload.getOldValue() != null) {
            return;
        }
        String ruleCode = configClient.getConfig(CODE, String.class);
        if (Strings.isNullOrEmpty(ruleCode)) {
            return;
        }
        Long userId = payload.getNewValue().getUserId();
        UserService.UserDTO user = userService.list(UserService.ListReq.builder()
                .id(userId)
                .build()).stream().findFirst().orElse(null);
        if (user == null) {
            return;
        }

        mcsMsgApi.send(McsMsgApi.SendReq.builder()
                .ruleCode(ruleCode)
                .userId(userId)
                .params(Map.of("nickName", user.getNickName(),
                        "loginType", payload.getNewValue().getLoginType().getDesc(),
                        "loginIp", payload.getNewValue().getLoginIp(),
                        "loginOs", payload.getNewValue().getLoginOs(),
                        "loginTime", DateTimeUtils.prettyFormat(payload.getNewValue().getLoginTime())))
                .bizType("USER")
                .bizNo(userId.toString())
                .build());

    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(UserEventCode.SESSION_UPSERTED, this::onSessionEvent, "onSessionEvent@SendLoginMcsMsgHandler");
    }
}
