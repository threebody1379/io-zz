package io.zz.member.coupon.service;

import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.entity.MemberCoupon;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 会员优惠券域统一的对象转换器（模板 / 券实例共用）。
 * <p>
 * implementationName 指定唯一实现类名，避免与同应用内其它 BeanConverter 的
 * MapStruct 实现类（Spring bean 名）冲突。
 */
@Mapper(componentModel = "spring", implementationName = "MemberCouponBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CouponTemplateService.CouponTemplateDTO fromCouponTemplate(CouponTemplate template);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberCouponService.MemberCouponDTO fromMemberCoupon(MemberCoupon coupon);
}
