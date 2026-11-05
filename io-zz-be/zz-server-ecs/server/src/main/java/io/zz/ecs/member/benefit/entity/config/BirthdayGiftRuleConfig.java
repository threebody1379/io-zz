package io.zz.ecs.member.benefit.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 生日礼遇规则配置（BIRTHDAY_GIFT）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BirthdayGiftRuleConfig implements IBenefitRuleConfig {

    /** 生日当月赠送积分 */
    private Integer giftPoints;

    /** 生日前多少天提前发放（0 表示生日当天） */
    private Integer advanceDays;
}
