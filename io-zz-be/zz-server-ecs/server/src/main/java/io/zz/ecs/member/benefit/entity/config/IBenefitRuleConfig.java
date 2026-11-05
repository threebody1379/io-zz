package io.zz.ecs.member.benefit.entity.config;

/**
 * 权益规则配置标记接口：每种 {@link io.zz.ecs.member.benefit.entity.MemberBenefitRule.Type}
 * 对应的配置类都实现本接口，便于 {@code Type#getConfigClass()} 统一引用与按类型反序列化校验。
 */
public interface IBenefitRuleConfig {
}
