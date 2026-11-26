package io.zz.mdm.foundation.entity;

import lombok.Getter;
import lombok.AllArgsConstructor;

/**
 * MDM 通用引用对象类型：标识附件 / 日志 / 联系人 / 银行账户 / 地址归属的主档类型。
 * 与 md_attachment / md_log / md_contact / md_bank / md_address 的 ref_type 列值一致（存枚举名）。
 */
@Getter
@AllArgsConstructor
public enum RefType {
    MATERIAL("物料"),
    SKU("SKU"),
    SUPPLIER("供应商"),
    CUSTOMER("客户"),
    STORE("店铺"),
    CONTRACT("合同"),
    ;

    private final String desc;
}
