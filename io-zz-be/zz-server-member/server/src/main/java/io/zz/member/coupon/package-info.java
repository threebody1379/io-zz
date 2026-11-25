/**
 * 会员优惠券域：优惠券模板与会员券实例的领域模型。
 * <p>
 * {@code entity.CouponTemplate} 定义券的类型 / 门槛 / 发放方式 / 有效期，
 * 类型专属参数放 config JSON（见 {@code entity.config}）；
 * {@code entity.MemberCoupon} 是发放给会员的券实例，发放时固化模板快照，
 * 后续模板变更不追溯影响已发放的券。
 * <p>
 * 发放 / 核销的行为入口与 service、controller 后续在此包下按 benefit 子域同构扩展。
 */
package io.zz.member.coupon;
