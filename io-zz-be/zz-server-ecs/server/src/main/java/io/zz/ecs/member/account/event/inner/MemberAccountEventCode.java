package io.zz.ecs.member.account.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum MemberAccountEventCode implements IEventCode {
    MEMBER_ACCOUNT_UPSERTED("member-account-upserted", "会员账户变更"),
    ;

    private final String eventName;
    private final String desc;
}
