package io.zz.ecs.member.benefit.processor;

import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 会员权益发放处理器：发放入口按权益类型分发，把规则发放为会员的 {@link MemberBenefit} 实例。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>一次给一个会员发放一条权益，批量发放由发放入口循环调用，并按 {@code sourceNo} 做幂等；</li>
 *     <li>规则快照固化、权益落库与变更事件统一走
 *         {@link MemberBenefitService#upsert(MemberBenefitService.UpsertReq)}，处理器只处理各权益类型的差异化逻辑；</li>
 *     <li>处理器运行在发放入口的事务内，不在处理器内另开事务；</li>
 *     <li>兜底处理器用 {@link #FALLBACK_ORDER} 声明最低优先级，后续新增特定类型的实现会被优先选中。</li>
 * </ul>
 */
public interface ShipProcessor {

    /** 兜底处理器优先级：数值越大优先级越低。 */
    int FALLBACK_ORDER = Integer.MAX_VALUE;

    /** 是否支持发放该类型的权益。 */
    boolean supports(MemberBenefitRule.Type type);

    /** 同类型多实现时的优先级，数值越小越优先。 */
    default int order() {
        return 0;
    }

    /** 按权益规则给会员发放权益。 */
    ShipResult ship(ShipContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ShipContext {
        /** 接收权益的会员ID */
        private Long memberId;
        /** 发放依据的权益规则（名称 / 类型 / 配置 / 有效期 / 次数在发放时固化为快照） */
        private MemberBenefitRule rule;
        /** 发放来源（手动 / 自动 / 活动 / 补偿） */
        private MemberBenefit.Source source;
        /** 来源单号（如活动号、等级变更单号，用于发放幂等与追溯） */
        private String sourceNo;
        /** 发放时间（为空时由实现取当前时间） */
        private LocalDateTime grantTime;
        /** 摘要 */
        private String summary;
        /** 备注 */
        private String remark;
        /** 操作人（系统自动发放传 {@link WebOperator#SYS}） */
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(getMemberId(), "会员ID不能为空");
            Zssert.checkNonNull(getRule(), "权益规则不能为空");
            Zssert.checkNonNull(getRule().getId(), "权益规则ID不能为空");
            Zssert.checkNonNull(getRule().getType(), "权益类型不能为空");
            Zssert.checkNonNull(getSource(), "发放来源不能为空");
            Zssert.checkNonNull(getOperator(), "操作人不能为空");
        }
    }

    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ShipResult {
        /** 是否发放成功 */
        private final Boolean success;
        /** 发放后的权益实例 */
        private final MemberBenefitService.MemberBenefitDTO benefit;
        /** 失败 / 跳过原因 */
        private final String msg;

        public static ShipResult success(MemberBenefitService.MemberBenefitDTO benefit) {
            return ShipResult.builder()
                    .success(true)
                    .benefit(benefit)
                    .build();
        }

        public static ShipResult fail(String msg) {
            return ShipResult.builder()
                    .success(false)
                    .msg(msg)
                    .build();
        }
    }
}
