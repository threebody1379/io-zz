package io.zz.member.coupon.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 固定金额券配置（FIXED_AMOUNT）：满 N 元减 M 元，核销时按固定金额抵扣。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FixedAmountCouponConfig implements ICouponConfig {

    /** 抵扣金额（正数） */
    private BigDecimal amount;

    /** 最低订单金额（0 表示不限） */
    private BigDecimal minOrderAmount;
}
