package io.zz.sns.im.processor.message;

/** 消息服务操作：与 {@link io.zz.sns.im.service.ImMessageService} 的公开方法一一对应 */
public enum ImMessageAction {
    PAGE,
    AUDIT_PAGE,
    LIST,
    SYNC,
    SEND,
    FORWARD,
    ACCESSIBLE,
    RECALL,
    DELETE,
    SEARCH,
    CLEAR,
    SYSTEM_NOTICE,
}
