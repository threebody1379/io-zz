package io.zz.sns.im.ws;

import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import tools.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImWebSocketHandler extends TextWebSocketHandler {

    private static final int CMD_HEARTBEAT = 1;

    private final ImSessionRegistry registry;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        ZzAccount account = (ZzAccount) session.getAttributes().get(ImHandshakeInterceptor.ACCOUNT_ATTR);
        if (account == null || account.getAccountId() == null) {
            try {
                session.close(CloseStatus.POLICY_VIOLATION);
            } catch (Exception e) {
                log.warn("close invalid IM session failed", e);
            }
            return;
        }
        registry.register(account.getAccountId(), session);
        registry.broadcastPresence(account.getTenantId(), account.getAccountId(), true);
        log.info("IM WS connected, accountId = {}", account.getAccountId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            JsonNode node = JsonUtil.readTree(message.getPayload());
            if (node.path("cmd").asInt() == CMD_HEARTBEAT && session.isOpen()) {
                session.sendMessage(new TextMessage("{\"cmd\":1,\"data\":{}}"));
            }
        } catch (Exception e) {
            log.warn("invalid IM WS frame", e);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        offline(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("IM WS transport error", exception);
        offline(session);
    }

    private void offline(WebSocketSession session) {
        ZzAccount account = (ZzAccount) session.getAttributes().get(ImHandshakeInterceptor.ACCOUNT_ATTR);
        if (registry.remove(session) && account != null) {
            registry.broadcastPresence(account.getTenantId(), account.getAccountId(), false);
        }
    }
}
