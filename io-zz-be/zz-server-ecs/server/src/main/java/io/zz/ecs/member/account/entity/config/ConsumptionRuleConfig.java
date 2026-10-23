package io.zz.ecs.member.account.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 消费积分规则配置（CONSUMPTION）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConsumptionRuleConfig implements IPointRuleConfig {

    /** 每消费金额（元） */
    private BigDecimal spendAmount;

    /** 每消费 spendAmount 可获得的积分 */
    private Integer earnPoints;

    /** 单笔最多可获得积分（null 或 0 表示不限制） */
    private Integer maxPointsPerTrans;
}
