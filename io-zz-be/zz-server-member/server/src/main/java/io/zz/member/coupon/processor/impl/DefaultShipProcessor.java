package io.zz.member.coupon.processor.impl;

import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.entity.MemberCoupon;
import io.zz.member.coupon.processor.ShipProcessor;
import io.zz.member.coupon.service.MemberCouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 默认优惠券发放处理器：兜底支持所有券类型，按模板给会员生成券实例。
 * 名称 / 类型 / 配置等模板快照、有效期与变更事件统一由
 * {@link MemberCouponService#upsert(MemberCouponService.UpsertReq)} 处理。
 * 后续某类券需要差异化发放时，新增支持该类型且优先级更高的处理器即可。
 */
@Component("couponDefaultShipProcessor")
@RequiredArgsConstructor
public class DefaultShipProcessor implements ShipProcessor {

    private final MemberCouponService memberCouponService;

    @Override
    public boolean supports(CouponTemplate.Type type) {
        return type != null;
    }

    @Override
    public int order() {
        return FALLBACK_ORDER;
    }

    @Override
    public ShipResult ship(ShipContext context) {
        context.check();
        MemberCoupon coupon = MemberCoupon.builder()
                .memberId(context.getMemberId())
                .templateId(context.getTemplate().getId())
                .source(context.getSource())
                .sourceNo(context.getSourceNo())
                .grantTime(context.getGrantTime())
                .summary(context.getSummary())
                .remark(context.getRemark())
                .build();
        MemberCouponService.UpsertDTO upserted = memberCouponService.upsert(
                MemberCouponService.UpsertReq.builder()
                        .coupon(coupon)
                        .scene("发放会员优惠券")
                        .operator(context.getOperator())
                        .build());
        return ShipResult.success(upserted.getCoupon());
    }
}
