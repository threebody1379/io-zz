package io.zz.sns.external.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * SNS 私信内部事件码：会话水位变化与消息落库。
 */
@Getter
@AllArgsConstructor
public enum MessageEventCode implements IEventCode {
    CONVERSATION_UPSERTED("sns-conversation-upserted", "SNS私信会话变更"),
    MESSAGE_INSERTED("sns-message-inserted", "SNS私信消息写入"),
    ;

    private final String eventName;
    private final String desc;
}
