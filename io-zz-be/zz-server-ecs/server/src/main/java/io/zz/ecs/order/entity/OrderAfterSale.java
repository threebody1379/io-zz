package io.zz.ecs.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 售后单：覆盖「取消订单 / 仅退款 / 退货退款 / 换货」四类逆向交易。
 * <p>
 * 售后单挂靠原订单（{@link #orderId} / {@link #orderNo}），但独立建表、独立生命周期：
 * 一个订单可多次售后（例如先退一件、再换一件），{@link #afterSaleNo} 全局唯一。
 * 退款金额 / 物流 / 换货信息全部落在售后单，订单主表的 {@code refund_amount} 由退款回写汇总。
 * <p>
 * 状态机（{@link Status}）按「可到达本状态的来源集合」做 CAS，禁止任意跳转；
 * 不同售后类型共用同一套状态，只是流转分支不同（取消不必寄回、换货不退款而发新货）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_after_sale", autoResultMap = true)
public class OrderAfterSale extends UpsertTenantEntity {

    /** 售后单号前缀：与 MyBatis-Plus 雪花ID拼接成单号（{@code AS + IdWorker.getIdStr()}） */
    public static final String AFTER_SALE_NO_PREFIX = "AS";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 售后单号（唯一，后端生成；创建后不可变） */
    private String afterSaleNo;

    /** 关联订单ID（order.id） */
    private Long orderId;

    /** 关联订单号（冗余，便于按单号追溯） */
    private String orderNo;

    /** 会员ID（member.id，冗余，便于按会员查售后） */
    private Long memberId;

    /** 商户ID（merchant.id，冗余，便于按商户查售后） */
    private Long merchantId;

    /** 门店ID（merchant_store.id，冗余，便于按门店查售后） */
    private Long storeId;

    /** 售后类型，见 {@link Type} */
    private Type type;

    /** 售后状态，见 {@link Status} */
    private Status status;

    /** 申请原因类型，见 {@link ReasonType}（结构化便于统计，描述文本放 {@link #reason}） */
    private ReasonType reasonType;

    /** 申请原因描述（自由文本） */
    private String reason;

    /** 凭证图片（JSON 数组，最多 9 张），存完整 URL / 路径 */
    @com.baomidou.mybatisplus.annotation.TableField(typeHandler = Jackson3TypeHandler.class)
    private List<String> images;

    /** 申请件数（按明细数量汇总，列表展示用） */
    private Integer applyQuantity;

    /** 申请退款金额（按明细退款金额汇总；仅退款 / 退货退款有值，取消订单视是否已付款而定） */
    private BigDecimal refundAmount;

    /** 实际退款金额（退款执行后回写，初始 0） */
    private BigDecimal actualRefundAmount;

    /** 原支付单号（退款时按此定位支付中心支付单，仅退款 / 退货退款 / 已付款取消有值） */
    private String payNo;

    /** 退款单号（退款执行后回写，对齐 pay_refund.refund_no） */
    private String refundNo;

    // —— 买家寄回物流（退货退款 / 换货）——
    /** 退回物流公司 */
    private String returnLogisticsCompany;
    /** 退回物流单号 */
    private String returnLogisticsNo;
    /** 买家寄回时间 */
    private LocalDateTime returnTime;

    // —— 换货寄出物流（换货）——
    /** 换货发出物流公司 */
    private String exchangeLogisticsCompany;
    /** 换货发出物流单号 */
    private String exchangeLogisticsNo;
    /** 换货发出时间 */
    private LocalDateTime exchangeSendTime;

    /** 换货产生的新订单号（换货审核通过、生成换货订单后回写） */
    private String exchangeOrderNo;

    // —— 审核 ——
    /** 审核时间 */
    private LocalDateTime auditTime;
    /** 审核人ID */
    private Long auditorId;
    /** 审核人 */
    private String auditor;
    /** 审核备注（拒绝原因 / 处理说明） */
    private String auditRemark;

    /** 撤销原因（用户主动关闭售后） */
    private String cancelReason;

    /** 备注 */
    private String remark;

    /** 申请时间（建单即填） */
    private LocalDateTime applyTime;

    /** 完成时间（退款成功 / 换货发出） */
    private LocalDateTime finishTime;

    /** 关闭时间（用户撤销 / 超时未处理） */
    private LocalDateTime closeTime;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 售后类型。
     * <p>
     * 取消订单属于「未履约逆向」：未付款直接关闭订单，已付款需先退款；
     * 仅退款 / 退货退款属于「已履约逆向」，差异在于是否寄回实物；
     * 换货不改金额，而是发同/异款新货。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        CANCEL("取消订单"),
        REFUND("仅退款"),
        RETURN_REFUND("退货退款"),
        EXCHANGE("换货"),
        ;
        private final String desc;
    }

    /**
     * 售后状态机。
     * <p>
     * 主分支（退款类）：APPLYING → APPROVED → REFUNDING → COMPLETED；
     * 需寄回的（退货退款 / 换货）：APPROVED → WAITING_RETURN → RETURNED；
     * 退货退款从 RETURNED → REFUNDING；换货从 RETURNED → EXCHANGING → COMPLETED（发新货）；
     * 取消订单（未付款）从 APPROVED 直接 COMPLETED，已付款则走 REFUNDING。
     * 任意未终态可 CLOSED（用户撤销 / 超时未审核）。
     * <p>
     * 流转约束声明在枚举里（与 {@code Order.Status} 一致）：每个状态携带「可到达本状态的来源集合」，
     * 变更时按该集合做 CAS。常量按流转方向排列：声明 prev 只能引用已声明的常量。
     */
    @Getter
    @AllArgsConstructor
    public enum Status {
        APPLYING("待审核", Set::of),
        APPROVED("已同意", () -> Set.of(APPLYING)),
        REJECTED("已拒绝", () -> Set.of(APPLYING)),
        WAITING_RETURN("待寄回", () -> Set.of(APPROVED)),
        RETURNED("已寄回", () -> Set.of(WAITING_RETURN)),
        REFUNDING("退款中", () -> Set.of(APPROVED, RETURNED)),
        EXCHANGING("换货处理中", () -> Set.of(RETURNED)),
        COMPLETED("已完成", () -> Set.of(APPROVED, REFUNDING, EXCHANGING)),
        CLOSED("已关闭", () -> Set.of(APPLYING, APPROVED, WAITING_RETURN, RETURNED)),
        ;

        private final String desc;

        /**
         * 可到达本状态的来源集合，作为状态变更的 CAS 前置集合。
         * 空集表示只由建单产生（APPLYING），不接受动作推进。
         */
        @Getter(AccessLevel.NONE)
        private final Supplier<Set<Status>> prevSupplier;

        /** 上一批可到达状态 */
        public Set<Status> getPrev() {
            return prevSupplier.get();
        }

        /** 是否终态（终态售后不再接受状态推进） */
        public boolean isFinal() {
            return this == REJECTED || this == COMPLETED || this == CLOSED;
        }
    }

    /**
     * 售后原因类型（结构化，便于统计与客服路由）；自由文本放 {@link #reason}。
     */
    @Getter
    @AllArgsConstructor
    public enum ReasonType {
        NOT_WANT("不想要了"),
        QUALITY("质量问题"),
        WRONG_DAMAGED("错发/漏发/破损"),
        SIZE("尺寸/规格不符"),
        LOGISTICS("物流问题"),
        OTHER("其它"),
        ;
        private final String desc;
    }

    /**
     * 特性位。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ABNORMAL(1L << 0, "异常单"),
        ;
        private final long mask;
        private final String desc;
    }
}
