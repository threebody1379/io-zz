package io.zz.sns.im.ws;

import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 单实例内存会话注册表：accountId → sessions。多副本部署时推送会丢，扩容前需接 Redis pub/sub。
 */
@Slf4j
@Component
public class ImSessionRegistry {

    private final Map<Long, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();

    public void register(Long accountId, WebSocketSession session) {
        sessions.computeIfAbsent(accountId, key -> new CopyOnWriteArraySet<>()).add(session);
    }

    public void remove(WebSocketSession session) {
        ZzAccount account = accountOf(session);
        if (account != null && account.getAccountId() != null) {
            Set<WebSocketSession> accountSessions = sessions.get(account.getAccountId());
            if (accountSessions != null) {
                accountSessions.remove(session);
                if (accountSessions.isEmpty()) {
                    sessions.remove(account.getAccountId());
                }
            }
        }
    }

    /** 按租户校验后推送；命令字沿用 box-im 语义 */
    public void push(Long tenantId, Collection<Long> accountIds, int cmd, Object data) {
        if (accountIds == null || accountIds.isEmpty()) {
            return;
        }
        String payload = JsonUtil.toJsonString(Map.of("cmd", cmd, "data", data == null ? Map.of() : data));
        for (Long accountId : accountIds) {
            Set<WebSocketSession> accountSessions = sessions.get(accountId);
            if (accountSessions == null) {
                continue;
            }
            for (WebSocketSession session : accountSessions) {
                ZzAccount account = accountOf(session);
                if (!session.isOpen() || account == null
                        || !Objects.equals(account.getTenantId(), tenantId)) {
                    continue;
                }
                try {
                    session.sendMessage(new TextMessage(payload));
                } catch (IOException e) {
                    log.warn("IM WS push failed, accountId = {}", accountId, e);
                    remove(session);
                }
            }
        }
    }

    private ZzAccount accountOf(WebSocketSession session) {
        Object value = session.getAttributes().get(ImHandshakeInterceptor.ACCOUNT_ATTR);
        return value instanceof ZzAccount account ? account : null;
    }
}
