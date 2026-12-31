package io.zz.member.coupon.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 折扣券配置（DISCOUNT）：按订单金额乘折扣率抵扣，可设置最低门槛与最高优惠额。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DiscountCouponConfig implements ICouponConfig {

    /** 折扣率：0 < rate < 1，如 0.85 表示 8.5 折 */
    private BigDecimal rate;

    /** 最低订单金额（0 表示不限） */
    private BigDecimal minOrderAmount;

    /** 最高优惠金额（0 表示不限） */
    private BigDecimal maxDiscountAmount;
}
