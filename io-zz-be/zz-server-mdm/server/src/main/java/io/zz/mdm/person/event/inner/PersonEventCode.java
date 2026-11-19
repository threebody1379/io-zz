package io.zz.mdm.person.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 人员主数据域内部事件码：人员变更。 */
@Getter
@AllArgsConstructor
public enum PersonEventCode implements IEventCode {
    PERSON_UPSERTED("mdm-person-upserted", "人员变更"),
    ;

    private final String eventName;
    private final String desc;
}
