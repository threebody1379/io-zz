package io.zz.iam.account.event.inner.handler;

import com.google.common.base.Strings;
import io.zz.infra.mcs.api.McsMsgApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.utils.DateTimeUtils;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.iam.account.event.inner.AccountEventCode;
import io.zz.iam.account.event.inner.payload.AccountSessionUpsertedPayload;
import io.zz.iam.account.service.AccountService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class SendLoginMcsMsgHandler {
    private static final String CODE = "iam.account.login.welcome.mcs.rule";
    private final EventConsumer eventConsumer;
    private final ConfigClient configClient;
    private final McsMsgApi mcsMsgApi;
    private final AccountService accountService;

    public void onSessionEvent(Event event, EventConsumer.Context context) {
        AccountSessionUpsertedPayload payload = event.normalize(AccountSessionUpsertedPayload.class);
        if (payload.getOldValue() != null) {
            return;
        }
        String ruleCode = configClient.getConfig(CODE, String.class);
        if (Strings.isNullOrEmpty(ruleCode)) {
            return;
        }
        Long accountId = payload.getNewValue().getAccountId();
        AccountService.AccountDTO account = accountService.list(AccountService.ListReq.builder()
                .id(accountId)
                .build()).stream().findFirst().orElse(null);
        if (account == null) {
            return;
        }

        mcsMsgApi.send(McsMsgApi.SendReq.builder()
                .ruleCode(ruleCode)
                .accountId(accountId)
                .params(Map.of("nickName", account.getAccountName(),
                        "loginType", payload.getNewValue().getLoginType().getDesc(),
                        "loginIp", payload.getNewValue().getLoginIp(),
                        "loginOs", payload.getNewValue().getLoginOs(),
                        "loginTime", DateTimeUtils.prettyFormat(payload.getNewValue().getLoginTime())))
                .bizType("ACCOUNT")
                .bizNo(accountId.toString())
                .build());

    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(AccountEventCode.SESSION_UPSERTED, this::onSessionEvent, "onSessionEvent@SendLoginMcsMsgHandler");
    }
}
