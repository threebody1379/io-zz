package io.zz.ecs.member.benefit.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 会员折扣规则配置（DISCOUNT）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DiscountRuleConfig implements IBenefitRuleConfig {

    /** 折扣率，取值 (0,1]，如 0.85 表示 85 折 */
    private BigDecimal discountRate;

    /** 订单满多少元可用（null 或 0 表示不设门槛） */
    private BigDecimal minAmount;

    /** 单笔最多优惠金额（null 表示不限制） */
    private BigDecimal maxDiscountAmount;
}
