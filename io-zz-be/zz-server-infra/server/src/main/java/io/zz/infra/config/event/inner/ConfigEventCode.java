package io.zz.infra.config.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum ConfigEventCode implements IEventCode {
    CONFIG_UPSERTED("config-upserted", "服务配置变更"),
    CONFIG_VALUE_UPSERTED("config-value-upserted", "配置项变更"),
    ;

    private final String eventName;
    private final String desc;
}
