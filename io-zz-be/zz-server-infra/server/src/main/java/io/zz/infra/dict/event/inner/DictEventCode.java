package io.zz.infra.dict.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum DictEventCode implements IEventCode {
    DICT_UPSERTED("dict-upserted", "字典变更"),
    DICT_VALUE_UPSERTED("dict-value-upserted", "字典取值变更"),
    ;

    private final String eventName;
    private final String desc;
}
