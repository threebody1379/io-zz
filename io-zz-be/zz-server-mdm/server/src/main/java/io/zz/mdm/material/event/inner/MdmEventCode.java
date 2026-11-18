package io.zz.mdm.material.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 物料主数据域内部事件码（ADR-0002）：只保留主物料变更，其余对象不发事件。
 */
@Getter
@AllArgsConstructor
public enum MdmEventCode implements IEventCode {
    MATERIAL_UPSERTED("material-upserted", "物料变更"),
    ;

    private final String eventName;
    private final String desc;
}
