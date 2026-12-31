package io.zz.sns.im.processor.conversation;

import io.zz.sns.im.ws.ImSessionRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class OnlineAccountIdsConversationProcessor implements ImConversationProcessor {

    private final ImSessionRegistry sessionRegistry;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.ONLINE_ACCOUNT_IDS;
    }

    @Override
    public Object process(Object... args) {
        return sessionRegistry.onlineAccountIds((Long) args[0]);
    }
}
