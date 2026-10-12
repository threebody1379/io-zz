package io.zz.agent.agent.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum AgentEventCode implements IEventCode {
    AGENT_UPSERTED("agent-upserted", "智能体变更"),
    AGENT_USER_SESSION_UPSERTED("agent-user-session-upserted", "用户会话关联变更"),
    ;

    private final String eventName;
    private final String desc;
}
