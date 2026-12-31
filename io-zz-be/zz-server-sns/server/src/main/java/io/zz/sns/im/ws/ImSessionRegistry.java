package io.zz.sns.im.ws;

import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.stream.Collectors;

/**
 * 单实例内存会话注册表：accountId → sessions。多副本部署时推送会丢，扩容前需接 Redis pub/sub。
 */
@Slf4j
@Component
public class ImSessionRegistry {

    /** 在线状态变更推送，data = { accountId, online } */
    public static final int CMD_PRESENCE = 11;

    private final Map<Long, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();

    public void register(Long accountId, WebSocketSession session) {
        sessions.computeIfAbsent(accountId, key -> new CopyOnWriteArraySet<>()).add(session);
    }

    /** @return 该账号是否已完全下线（最后一个会话关闭） */
    public boolean remove(WebSocketSession session) {
        ZzAccount account = accountOf(session);
        if (account == null || account.getAccountId() == null) {
            return false;
        }
        Set<WebSocketSession> accountSessions = sessions.get(account.getAccountId());
        if (accountSessions == null) {
            return false;
        }
        accountSessions.remove(session);
        if (!accountSessions.isEmpty()) {
            return false;
        }
        sessions.remove(account.getAccountId(), accountSessions);
        return true;
    }

    /** 指定账号在当前租户是否至少有一个有效 WebSocket 会话 */
    public boolean isOnline(Long tenantId, Long accountId) {
        if (tenantId == null || accountId == null) {
            return false;
        }
        Set<WebSocketSession> accountSessions = sessions.get(accountId);
        if (accountSessions == null) {
            return false;
        }
        return accountSessions.stream().anyMatch(session ->
                session.isOpen() && tenantId.equals(tenantOf(session)));
    }

    /** 当前租户的在线账号 ID 集合 */
    public Set<Long> onlineAccountIds(Long tenantId) {
        if (tenantId == null) {
            return Set.of();
        }
        return sessions.entrySet().stream()
                .filter(entry -> entry.getValue().stream()
                        .anyMatch(session -> session.isOpen() && tenantId.equals(tenantOf(session))))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /** 向同租户其他在线账号广播上下线；多副本部署时仅覆盖本实例会话 */
    public void broadcastPresence(Long tenantId, Long accountId, boolean online) {
        if (tenantId == null || accountId == null) {
            return;
        }
        Map<String, Object> data = Map.of("accountId", accountId, "online", online);
        String payload = JsonUtil.toJsonString(Map.of("cmd", CMD_PRESENCE, "data", data));
        List<WebSocketSession> recipients = sessions.values().stream()
                .flatMap(Set::stream)
                .filter(session -> session.isOpen()
                        && tenantId.equals(tenantOf(session))
                        && !accountId.equals(accountIdOf(session)))
                .toList();
        for (WebSocketSession session : recipients) {
            try {
                session.sendMessage(new TextMessage(payload));
            } catch (IOException e) {
                log.warn("IM WS presence push failed, tenantId = {}, accountId = {}", tenantId, accountId, e);
                remove(session);
            }
        }
    }

    private Long tenantOf(WebSocketSession session) {
        ZzAccount account = accountOf(session);
        return account == null ? null : account.getTenantId();
    }

    private Long accountIdOf(WebSocketSession session) {
        ZzAccount account = accountOf(session);
        return account == null ? null : account.getAccountId();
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
