package io.zz.iam.account.event.inner.handler;

import com.google.common.base.Strings;
import io.zz.infra.mcs.api.McsMsgApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.iam.account.event.inner.AccountEventCode;
import io.zz.iam.account.event.inner.payload.AccountUpsertedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class SendWelcomeMcsMsgHandler {
    private static final String CODE = "iam.account.welcome.mcs.rule";
    private final EventConsumer eventConsumer;
    private final ConfigClient configClient;
    private final McsMsgApi mcsMsgApi;

    public void onAccountEvent(Event event, EventConsumer.Context context) {
        AccountUpsertedPayload payload = event.normalize(AccountUpsertedPayload.class);
        if (payload.getOldValue() != null) {
            return;
        }
        String ruleCode = configClient.getConfig(CODE, String.class);
        if (Strings.isNullOrEmpty(ruleCode)) {
            return;
        }
        Long accountId = payload.getNewValue().getId();
        mcsMsgApi.send(McsMsgApi.SendReq.builder()
                .ruleCode(ruleCode)
                .accountId(accountId)
                .params(Map.of("nickName", payload.getNewValue().getAccountName()))
                .bizType("ACCOUNT")
                .bizNo(accountId.toString())
                .build());

    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(AccountEventCode.ACCOUNT_UPSERTED, this::onAccountEvent, "onAccountEvent@AccountHandler");
    }
}
