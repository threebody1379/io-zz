package io.zz.member.coupon.processor;

import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.entity.MemberCoupon;
import io.zz.member.coupon.service.MemberCouponService;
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
 * 优惠券发放处理器：发放入口按券类型分发，把模板发放为会员的 {@link MemberCoupon} 实例。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>一次给一个会员发放一张券，批量发放由发放入口循环调用，并按 {@code sourceNo} 做幂等；</li>
 *     <li>模板快照固化、券落库与变更事件后续统一走 CouponService 的 upsert，处理器只处理差异逻辑；</li>
 *     <li>处理器运行在发放入口的事务内，不在处理器内另开事务；</li>
 *     <li>兜底处理器用 {@link #FALLBACK_ORDER} 声明最低优先级，后续新增特定类型的实现会被优先选中。</li>
 * </ul>
 */
public interface ShipProcessor {

    /** 兜底处理器优先级：数值越大优先级越低。 */
    int FALLBACK_ORDER = Integer.MAX_VALUE;

    /** 是否支持发放该类型的券。 */
    boolean supports(CouponTemplate.Type type);

    /** 同类型多实现时的优先级，数值越小越优先。 */
    default int order() {
        return 0;
    }

    /** 按券模板给会员发放优惠券。 */
    ShipResult ship(ShipContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ShipContext {
        /** 接收优惠券的会员ID */
        private Long memberId;
        /** 发放依据的券模板（名称 / 类型 / 配置 / 有效期在发放时固化为快照） */
        private CouponTemplate template;
        /** 发放来源 */
        private MemberCoupon.Source source;
        /** 来源单号（如活动号、领取单号，用于发放幂等与追溯） */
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
            Zssert.checkNonNull(getTemplate(), "优惠券模板不能为空");
            Zssert.checkNonNull(getTemplate().getId(), "优惠券模板ID不能为空");
            Zssert.checkNonNull(getTemplate().getType(), "券类型不能为空");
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
        /** 发放后的券实例 */
        private final MemberCouponService.MemberCouponDTO coupon;
        /** 失败 / 跳过原因 */
        private final String msg;

        public static ShipResult success(MemberCouponService.MemberCouponDTO coupon) {
            return ShipResult.builder()
                    .success(true)
                    .coupon(coupon)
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
