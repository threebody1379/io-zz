package io.zz.member.benefit.processor.impl;

import io.zz.member.benefit.entity.MemberBenefit;
import io.zz.member.benefit.processor.UseProcessor;
import io.zz.member.benefit.service.MemberBenefitService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 默认权益核销处理器：兜底支持所有权益类型，累加 usedCount，次数用尽时置为 EXHAUSTED。
 * 状态、有效期与剩余次数的通用校验由核销入口完成；更新与变更事件统一走
 * {@link MemberBenefitService#upsert(MemberBenefitService.UpsertReq)}。
 */
@Component("benefitDefaultUseProcessor")
@RequiredArgsConstructor
public class DefaultUseProcessor implements UseProcessor {

    private final MemberBenefitService memberBenefitService;

    @Override
    public boolean supports(MemberBenefit benefit) {
        return benefit != null;
    }

    @Override
    public int order() {
        return FALLBACK_ORDER;
    }

    @Override
    public UseResult use(UseContext context) {
        context.check();
        MemberBenefit benefit = context.getBenefit();
        int total = Optional.ofNullable(benefit.getTotalCount()).orElse(0);
        int used = Optional.ofNullable(benefit.getUsedCount()).orElse(0) + context.getCount();

        MemberBenefit update = new MemberBenefit();
        update.setId(benefit.getId());
        update.setUsedCount(used);
        // totalCount = 0 表示不限次数，无需推进状态
        if (total > 0 && used >= total) {
            update.setStatus(MemberBenefit.Status.EXHAUSTED);
        }
        update.setSummary(context.getSummary());
        update.setRemark(context.getRemark());

        MemberBenefitService.UpsertDTO upserted = memberBenefitService.upsert(
                MemberBenefitService.UpsertReq.builder()
                        .benefit(update)
                        .scene("核销会员权益")
                        .operator(context.getOperator())
                        .build());
        return UseResult.success(upserted.getBenefit());
    }
}
