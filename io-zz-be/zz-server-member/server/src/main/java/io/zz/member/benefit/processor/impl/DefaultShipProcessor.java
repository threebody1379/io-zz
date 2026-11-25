package io.zz.member.benefit.processor.impl;

import io.zz.member.benefit.entity.MemberBenefit;
import io.zz.member.benefit.entity.MemberBenefitRule;
import io.zz.member.benefit.processor.ShipProcessor;
import io.zz.member.benefit.service.MemberBenefitService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 默认权益发放处理器：兜底支持所有权益类型，按规则给会员生成权益实例。
 * 名称 / 类型 / 配置等规则快照、次数与有效期、变更事件统一由
 * {@link MemberBenefitService#upsert(MemberBenefitService.UpsertReq)} 处理。
 * 后续某类权益需要差异化发放时，新增支持该类型且优先级更高的处理器即可。
 */
@Component("benefitDefaultShipProcessor")
@RequiredArgsConstructor
public class DefaultShipProcessor implements ShipProcessor {

    private final MemberBenefitService memberBenefitService;

    @Override
    public boolean supports(MemberBenefitRule.Type type) {
        return type != null;
    }

    @Override
    public int order() {
        return FALLBACK_ORDER;
    }

    @Override
    public ShipResult ship(ShipContext context) {
        context.check();
        MemberBenefit benefit = MemberBenefit.builder()
                .memberId(context.getMemberId())
                .ruleId(context.getRule().getId())
                .source(context.getSource())
                .sourceNo(context.getSourceNo())
                .grantTime(context.getGrantTime())
                .summary(context.getSummary())
                .remark(context.getRemark())
                .build();
        MemberBenefitService.UpsertDTO upserted = memberBenefitService.upsert(
                MemberBenefitService.UpsertReq.builder()
                        .benefit(benefit)
                        .scene("发放会员权益")
                        .operator(context.getOperator())
                        .build());
        return ShipResult.success(upserted.getBenefit());
    }
}
