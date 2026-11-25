package io.zz.member.coupon.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 优惠券域内部事件码：模板变更与券实例变更分别消费，统一落到 member_log。
 */
@Getter
@AllArgsConstructor
public enum CouponEventCode implements IEventCode {
    COUPON_TEMPLATE_UPSERTED("coupon-template-upserted", "优惠券模板变更"),
    MEMBER_COUPON_UPSERTED("member-coupon-upserted", "会员优惠券变更"),
    ;

    private final String eventName;
    private final String desc;
}
