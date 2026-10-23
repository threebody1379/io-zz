package io.zz.ecs.member.account.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 签到积分规则配置（CHECKIN）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CheckinRuleConfig implements IPointRuleConfig {

    /** 每次签到可获得的积分 */
    private Integer pointsPerCheckin;

    /** 签到循环周期（天，null 或 0 表示不循环） */
    private Integer cycleDays;

    /** 一个循环周期内签满 cycleDays 天的额外奖励积分 */
    private Integer cycleBonusPoints;
}
