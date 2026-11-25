package io.zz.ecs.goods.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 归属对象类型枚举（通用）：标识一条记录挂到哪种业务对象上。
 * <p>
 * 附件（goods_attachment）与属性关联（goods_attr_ref）共用：SPU / SPU_SKU / CATEGORY。
 * 与数据库 ref_type 列值一致（存枚举名）。
 */
@Getter
@AllArgsConstructor
public enum RefTypeEnum {
    SPU("商品SPU"),
    /** SPU 下绑定的销售 SKU（goods_spu_sku.id），非 MDM SKU */
    SPU_SKU("SPU销售SKU"),
    CATEGORY("商品分类");

    private final String desc;
}
