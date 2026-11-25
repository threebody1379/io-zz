package io.zz.member.coupon.entity.config;

/**
 * 优惠券类型配置标记接口：每种 {@link io.zz.member.coupon.entity.CouponTemplate.Type}
 * 对应的配置类都实现本接口，便于 {@code Type#getConfigClass()} 统一引用与按类型反序列化校验。
 */
public interface ICouponConfig {
}
