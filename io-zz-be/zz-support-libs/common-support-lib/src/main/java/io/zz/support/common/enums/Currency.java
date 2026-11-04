package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 币种（对齐支付中心 pay_order.currency），当前仅支持人民币。
 */
@Getter
@AllArgsConstructor
public enum Currency {
    CNY("人民币"),
    ;

    private final String desc;
}
