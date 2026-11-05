package io.zz.ecs.member.benefit.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 免运费规则配置（FREE_SHIPPING）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FreeShippingRuleConfig implements IBenefitRuleConfig {

    /** 订单满多少元包邮（null 或 0 表示无条件包邮） */
    private BigDecimal minAmount;

    /** 单笔最多减免运费（null 表示不限制） */
    private BigDecimal maxShippingFee;
}
