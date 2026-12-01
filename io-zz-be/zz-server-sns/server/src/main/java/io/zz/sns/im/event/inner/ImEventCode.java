package io.zz.sns.im.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ImEventCode implements IEventCode {
    IM_MESSAGE_INSERTED("sns-im-message-inserted", "内部IM消息写入"),
    IM_MESSAGE_RECALLED("sns-im-message-recalled", "内部IM消息撤回"),
    IM_MESSAGE_DELETED("sns-im-message-deleted", "内部IM消息删除水位写入"),
    IM_FAVORITE_UPSERTED("sns-im-favorite-upserted", "内部IM收藏状态变更"),
    IM_MESSAGE_PIN_UPSERTED("sns-im-message-pin-upserted", "内部IM消息置顶状态变更"),
    IM_CONVERSATION_SETTING_UPSERTED("sns-im-conversation-setting-upserted", "内部IM会话设置变更"),
    IM_GROUP_UPSERTED("sns-im-group-upserted", "内部IM群变更"),
    IM_GROUP_MEMBERS_CHANGED("sns-im-group-members-changed", "内部IM群成员变更"),
    ;
    private final String eventName;
    private final String desc;
}
