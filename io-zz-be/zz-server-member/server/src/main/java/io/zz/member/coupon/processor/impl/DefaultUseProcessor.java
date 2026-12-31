package io.zz.member.coupon.processor.impl;

import io.zz.member.coupon.entity.MemberCoupon;
import io.zz.member.coupon.processor.UseProcessor;
import io.zz.member.coupon.service.MemberCouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 默认优惠券核销处理器：兜底支持所有券类型，把券状态推进为 USED 并写核销时间 / 订单号。
 * 状态与有效期校验由核销入口完成；更新与变更事件统一走
 * {@link MemberCouponService#upsert(MemberCouponService.UpsertReq)}。
 */
@Component("couponDefaultUseProcessor")
@RequiredArgsConstructor
public class DefaultUseProcessor implements UseProcessor {

    private final MemberCouponService memberCouponService;

    @Override
    public boolean supports(MemberCoupon coupon) {
        return coupon != null;
    }

    @Override
    public int order() {
        return FALLBACK_ORDER;
    }

    @Override
    public UseResult use(UseContext context) {
        context.check();
        MemberCoupon update = new MemberCoupon();
        update.setId(context.getCoupon().getId());
        update.setStatus(MemberCoupon.Status.USED);
        update.setUseTime(LocalDateTime.now());
        update.setOrderNo(context.getOrderNo());
        update.setSummary(context.getSummary());
        update.setRemark(context.getRemark());

        MemberCouponService.UpsertDTO upserted = memberCouponService.upsert(
                MemberCouponService.UpsertReq.builder()
                        .coupon(update)
                        .scene("核销会员优惠券")
                        .operator(context.getOperator())
                        .build());
        return UseResult.success(upserted.getCoupon());
    }
}
