package io.zz.sns.im.processor.conversation;

/** 会话服务操作：与 {@link io.zz.sns.im.service.ImConversationService} 的公开方法一一对应 */
public enum ImConversationAction {
    LIST,
    AUDIT_LIST,
    DETAIL,
    ENSURE_PRIVATE,
    LIST_ACCOUNT_OPTIONS,
    PROFILE,
    ONLINE_ACCOUNT_IDS,
    ENSURE_GROUP,
    TOUCH,
    MARK_READ,
    MARK_UNREAD,
}
