package io.zz.member.coupon.processor;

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

/**
 * 优惠券核销处理器：核销入口按已发放券分发，校验使用门槛并推进券状态。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>入口统一校验券状态 / 有效期，并对券行加 for update 行锁，处理器不重复加锁；</li>
 *     <li>状态推进与核销留痕后续统一走 CouponService 的 upsert 与 member_log，处理器只处理差异逻辑；</li>
 *     <li>处理器运行在核销入口的事务内；兜底处理器用 {@link #FALLBACK_ORDER} 声明最低优先级。</li>
 * </ul>
 */
public interface UseProcessor {

    /** 兜底处理器优先级：数值越大优先级越低。 */
    int FALLBACK_ORDER = Integer.MAX_VALUE;

    /** 是否支持核销该券（实现可按 {@code coupon.type} 或 config 区分）。 */
    boolean supports(MemberCoupon coupon);

    /** 同类型多实现时的优先级，数值越小越优先。 */
    default int order() {
        return 0;
    }

    /** 核销优惠券。 */
    UseResult use(UseContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UseContext {
        /** 已加行锁、且通过通用校验的券 */
        private MemberCoupon coupon;
        /** 核销关联订单号 */
        private String orderNo;
        /** 摘要 */
        private String summary;
        /** 备注 */
        private String remark;
        /** 操作人（系统自动核销传 {@link WebOperator#SYS}） */
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(getCoupon(), "会员优惠券不能为空");
            Zssert.checkNonNull(getCoupon().getId(), "会员优惠券ID不能为空");
            Zssert.checkNonNull(getOrderNo(), "核销订单号不能为空");
            Zssert.checkNonNull(getOperator(), "操作人不能为空");
        }
    }

    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class UseResult {
        /** 是否核销成功 */
        private final Boolean success;
        /** 核销后的券实例 */
        private final MemberCouponService.MemberCouponDTO coupon;
        /** 失败 / 跳过原因 */
        private final String msg;

        public static UseResult success(MemberCouponService.MemberCouponDTO coupon) {
            return UseResult.builder()
                    .success(true)
                    .coupon(coupon)
                    .build();
        }

        /** 带说明的成功结果：核销幂等命中时用它返回「已处理」提示 */
        public static UseResult success(MemberCouponService.MemberCouponDTO coupon, String msg) {
            return UseResult.builder()
                    .success(true)
                    .coupon(coupon)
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
