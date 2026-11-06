package io.zz.ecs.member.benefit.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 线下服务次数规则配置（OFFLINE_SERVICE）：当前唯一保留的权益类型。
 * <p>
 * 权益按「次数」交付：订单明细按 quantity 发放 N 份权益实例，每份的
 * {@code member_benefit_rule.use_limit} 决定可核销次数（0 表示不限），
 * 核销码即 {@code member_benefit.code}；核销由 {@code /member/benefit/use} 按次数扣减。
 * <p>
 * 折扣 / 免运费 / 积分倍率 / 生日礼遇等类型后续按需再加，当前不引入，保持规则模型简单。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OfflineServiceRuleConfig implements IBenefitRuleConfig {

    /** 线下服务名称（如到店洗车、理疗） */
    private String serviceName;

    /** 可核销门店ID（为空表示不限门店） */
    private Long storeId;

    /** 备注 */
    private String remark;
}
