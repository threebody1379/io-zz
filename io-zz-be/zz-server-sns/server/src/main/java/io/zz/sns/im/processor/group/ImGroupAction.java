package io.zz.sns.im.processor.group;

/** 群服务操作：与 {@link io.zz.sns.im.service.ImGroupService} 的公开方法一一对应 */
public enum ImGroupAction {
    LIST,
    DETAIL,
    UPSERT,
    ADD_MEMBERS,
    LIST_MEMBERS,
    IS_MEMBER,
    SET_MUTED,
    REMOVE_MEMBERS,
    MUTE_MEMBER,
    QUIT,
    CHECK_SENDABLE,
}
