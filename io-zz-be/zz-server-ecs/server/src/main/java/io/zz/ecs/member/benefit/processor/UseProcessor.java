package io.zz.ecs.member.benefit.processor;

import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 会员权益核销处理器：核销入口按已发放权益分发，扣减可用次数并推进权益状态。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>入口统一校验权益状态 / 有效期 / 剩余次数，并对权益行加 for update 行锁，处理器不重复加锁；</li>
 *     <li>次数扣减与状态推进统一走
 *         {@link MemberBenefitService#upsert(MemberBenefitService.UpsertReq)}，由 upsert 回查并发送变更事件；</li>
 *     <li>处理器运行在核销入口的事务内；兜底处理器用 {@link #FALLBACK_ORDER} 声明最低优先级，
 *         后续新增特定权益类型的实现会被优先选中。</li>
 * </ul>
 */
public interface UseProcessor {

    /** 兜底处理器优先级：数值越大优先级越低。 */
    int FALLBACK_ORDER = Integer.MAX_VALUE;

    /** 是否支持核销该权益（实现可按 {@code benefit.type} 或 config 区分）。 */
    boolean supports(MemberBenefit benefit);

    /** 同类型多实现时的优先级，数值越小越优先。 */
    default int order() {
        return 0;
    }

    /** 核销权益。 */
    UseResult use(UseContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UseContext {
        /** 已加行锁、且通过通用校验的权益 */
        private MemberBenefit benefit;
        /** 本次核销次数（正数） */
        private Integer count;
        /** 摘要 */
        private String summary;
        /** 备注 */
        private String remark;
        /** 操作人（系统自动核销传 {@link WebOperator#SYS}） */
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(getBenefit(), "会员权益不能为空");
            Zssert.checkNonNull(getBenefit().getId(), "会员权益ID不能为空");
            Zssert.checkNonNull(getCount(), "核销次数不能为空");
            Zssert.isTrue(getCount() > 0, "核销次数必须大于0");
            Zssert.checkNonNull(getOperator(), "操作人不能为空");
        }
    }

    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class UseResult {
        /** 是否核销成功 */
        private final Boolean success;
        /** 核销后的权益实例 */
        private final MemberBenefitService.MemberBenefitDTO benefit;
        /** 失败 / 跳过原因 */
        private final String msg;

        public static UseResult success(MemberBenefitService.MemberBenefitDTO benefit) {
            return success(benefit, null);
        }

        /** 带说明的成功结果：核销幂等命中时用它返回「已处理」提示 */
        public static UseResult success(MemberBenefitService.MemberBenefitDTO benefit, String msg) {
            return UseResult.builder()
                    .success(true)
                    .benefit(benefit)
                    .msg(msg)
                    .build();
        }

        public static UseResult fail(String msg) {
            return UseResult.builder()
                    .success(false)
                    .msg(msg)
                    .build();
        }
    }
}
