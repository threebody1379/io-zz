package io.zz.mdm.material.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 物料主数据域内部事件码：物料 / 品牌 / SKU 主档变更。
 */
@Getter
@AllArgsConstructor
public enum MdmEventCode implements IEventCode {
    MATERIAL_UPSERTED("material-upserted", "物料变更"),
    BRAND_UPSERTED("mdm-brand-upserted", "品牌变更"),
    SKU_UPSERTED("mdm-sku-upserted", "SKU变更"),
    ;

    private final String eventName;
    private final String desc;
}
