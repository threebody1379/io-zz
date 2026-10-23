package io.zz.ecs.member.account.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 积分抵扣规则配置（CONSUME 方向的 DEDUCT 类型）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DeductRuleConfig implements IPointRuleConfig {

    /** 每抵扣 1 元所需积分 */
    private Integer pointsPerAmount;

    /** 单笔最多抵扣金额（null 表示不限制） */
    private BigDecimal maxDeductAmount;
}
