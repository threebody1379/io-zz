package io.zz.ecs.member.benefit.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 积分倍率规则配置（POINT_MULTIPLIER）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PointMultiplierRuleConfig implements IBenefitRuleConfig {

    /** 积分倍率，如 2 表示双倍积分，必须大于等于 1 */
    private BigDecimal multiplier;

    /** 单笔最多额外赠送积分（null 表示不限制） */
    private Integer maxPointsPerTrans;
}
