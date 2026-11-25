package io.zz.member.coupon.event.inner.payload;

import io.zz.member.coupon.service.MemberCouponService;
import io.zz.support.common.web.WebOperator;
import lombok.*;

import java.io.Serializable;

/**
 * 会员优惠券变更事件体：四件套注解齐全，payload 内带 eventId 供日志 handler 幂等去重。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberCouponUpsertedPayload implements Serializable {
    private MemberCouponService.MemberCouponDTO newValue;
    private MemberCouponService.MemberCouponDTO oldValue;
    private WebOperator operator;
    private String scene;
    private String eventId;
}
