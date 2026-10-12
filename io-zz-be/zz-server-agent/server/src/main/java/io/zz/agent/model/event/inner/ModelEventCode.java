package io.zz.agent.model.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum ModelEventCode implements IEventCode {
    MODEL_CREDENTIAL_UPSERTED("model-credential-upserted", "凭证变更"),
    MODEL_UPSERTED("model-upserted", "模型变更"),
    MODEL_VENDOR_UPSERTED("model-vendor-upserted", "厂商变更"),
    ;

    private final String eventName;
    private final String desc;
}
