package io.zz.ecs.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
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
import java.util.Set;
import java.util.function.Supplier;

/**
 * 订单主表：自有商城订单的统一视图。
 * <p>
 * 主表只承载订单级信息与汇总额度，行级金额下沉到 {@link OrderItem}，
 * 优惠明细在 {@link OrderDiscount}，收款记录在 {@link OrderPayment}；
 * 商户 / 门店档案在 {@code io.zz.ecs.merchant} 模块，本表只存 {@link #merchantId}；
 * 门店编码 / 名称不冗余（改名会让快照失真），展示与支付取编码时按 ID 回查商户档案。
 * <p>
 * 表名 {@code order} 是 MySQL 保留字，{@code @TableName} 必须带反引号，否则生成的 SQL 语法错误。
 * 金额口径：totalAmount = itemAmount + freightAmount；payAmount = totalAmount - discountAmount；
 * paidAmount / refundAmount 由支付、退款回写。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "`order`", autoResultMap = true)
public class Order extends UpsertEntity {

    /** 订单号前缀：与 MyBatis-Plus 雪花ID拼接成单号（{@code OD + IdWorker.getIdStr()}） */
    public static final String ORDER_NO_PREFIX = "OD";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号（唯一，后端生成；创建后不可变） */
    private String orderNo;

    /** 订单类型，见 {@link OrderType} */
    private OrderType orderType;

    /** 订单来源平台，见 {@link Platform}（当前仅 SELF 自有商城） */
    private Platform sourcePlatform;

    /** 下单入口，见 {@link SourceChannel}（小程序 / APP / H5 / 线下 POS / 后台代客下单） */
    private SourceChannel sourceChannel;

    /**
     * 商户ID（merchant.id）。
     * <p>
     * 只存 ID：门店编码 / 名称以商户档案为准，展示时按 ID 回查；线下订单发起支付时需要的门店编码
     * （{@code pay_order.store_no}）也由支付侧按 ID 取，不在本表冗余（改名不会留下失真快照）。
     */
    private Long merchantId;

    /**
     * 会员ID（member.id）。
     * <p>
     * 同样只存 ID：昵称等会员信息以会员档案为准，展示时按 ID 回查；
     * 线下门店订单可以没有会员（允许为空）。
     */
    private Long memberId;

    /** 交易场景：线上 / 线下门店（对齐 pay_order.trade_scene） */
    private TradeScene tradeScene;

    /** 履约方式，见 {@link DeliveryType}（与交易场景正交：线上下单也可以门店自提） */
    private DeliveryType deliveryType;

    /** 收银终端号（线下 POS 下单快照，线上为空） */
    private String terminalNo;

    /** 收银员ID（线下订单，业绩与对账归属） */
    private Long cashierId;

    /** 订单状态，见 {@link Status} */
    private Status status;

    /** 支付状态，见 {@link PayStatus}（由支付表汇总回写，便于列表按支付维度过滤） */
    private PayStatus payStatus;

    /** 币种（默认 CNY，对齐 pay_order.currency） */
    private Currency currency;

    /** 订单行数（明细条数汇总，列表展示与统计用） */
    private Integer itemCount;

    /** 商品总件数（明细数量汇总，列表展示与统计用） */
    private Integer totalQuantity;

    /** 商品金额（各行小计之和） */
    private BigDecimal itemAmount;

    /** 运费 */
    private BigDecimal freightAmount;

    /** 优惠金额（平台优惠 + 商家优惠 + 积分抵扣等之和） */
    private BigDecimal discountAmount;

    /** 订单总金额 = itemAmount + freightAmount */
    private BigDecimal totalAmount;

    /** 应付金额 = totalAmount - discountAmount */
    private BigDecimal payAmount;

    /** 实收金额（支付成功后由支付记录累计回写） */
    private BigDecimal paidAmount;

    /** 已退金额（退款成功后累计回写） */
    private BigDecimal refundAmount;

    /** 收货人 */
    private String receiverName;

    /** 收货电话（加密存储） */
    @EncryptField
    private String receiverPhone;

    /** 省（收货地址快照，结构对齐 member_address） */
    private String receiverProvince;

    /** 省编码（region.code） */
    private String receiverProvinceCode;

    /** 市 */
    private String receiverCity;

    /** 市编码（region.code） */
    private String receiverCityCode;

    /** 区/县 */
    private String receiverDistrict;

    /** 区/县编码（region.code） */
    private String receiverDistrictCode;

    /** 镇/乡/街道（选填） */
    private String receiverTown;

    /** 镇编码（region.code，选填） */
    private String receiverTownCode;

    /** 详细地址（门牌号 / 街道） */
    private String receiverDetail;

    /** 买家留言 */
    private String buyerRemark;

    /** 卖家备注 */
    private String sellerRemark;

    /** 备注 */
    private String remark;

    /** 取消原因 */
    private String cancelReason;

    /** 下单时间 */
    private LocalDateTime orderTime;

    /** 待支付超时时间（到点由关单任务置为 CLOSED，对齐 pay_order.expire_time） */
    private LocalDateTime expireTime;

    /** 支付时间 */
    private LocalDateTime payTime;

    /** 发货 / 履约开始时间 */
    private LocalDateTime deliveryTime;

    /** 完成时间（确认收货 / 核销 / 离店） */
    private LocalDateTime finishTime;

    /** 取消时间 */
    private LocalDateTime cancelTime;

    /** 关闭时间（超时未支付等） */
    private LocalDateTime closeTime;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 订单来源平台：当前只支持自有商城。
     * <p>
     * 外部平台（天猫 / 京东 / 携程 / 美团等）暂不接入，后续对接时在此加枚举项 +
     * 拉单 / 回调适配实现，枚举名即落库值，长度不超过 {@code varchar(24)}。
     */
    @Getter
    @AllArgsConstructor
    public enum Platform {
        SELF("自有商城"),
        ;
        private final String desc;
    }

    /**
     * 订单类型：决定履约方式（发货 / 核销 / 入住 / 出行）。
     * <p>
     * 一个平台可以产多种类型（如美团既有外卖也有到店），类型与来源平台正交，分开放两个字段。
     */
    @Getter
    @AllArgsConstructor
    public enum OrderType {
        PHYSICAL("实物商品"),
        VIRTUAL("虚拟商品"),
        HOTEL("酒店住宿"),
        TICKET("门票玩乐"),
        FLIGHT("机票火车票"),
        FOOD("餐饮外卖"),
        EXCHANGE("换货"),
        OTHER("其它"),
        ;
        private final String desc;
    }

    /**
     * 订单状态。
     * <p>
     * 主流程：PENDING → PAID → FULFILLING / SHIPPED → COMPLETED；
     * 预售 / 定金场景：PENDING → PARTIAL_PAID（定金已付、待补尾款）→ PAID；
     * 逆向：PENDING / PARTIAL_PAID → CANCELLED / CLOSED（超时关闭，已收款项走退款），
     * 已支付订单走退款 REFUNDING → REFUNDED。
     * 虚拟 / 酒店 / 旅游类没有发货环节，用 FULFILLING 表达履约中（入住 / 出行 / 核销）。
     * <p>
     * 部分支付不是「已支付」：款项未齐不能发货 / 履约，但已收款可退，
     * 金额口径看 {@code paidAmount} / {@code payAmount}，支付维度看 {@link PayStatus#PARTIAL}。
     * <p>
     * 流转约束声明在枚举里（同 {@code PayOrder.Status}）：每个状态携带「可到达本状态的来源集合」
     * {@link #getPrev()}，状态变更按该集合做 CAS，禁止任意状态互相跳转。
     * 常量按流转方向排列：声明 prev 只能引用已声明的常量，所以目标状态必须排在来源状态之后。
     */
    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待支付", Set::of),
        PARTIAL_PAID("部分支付", () -> Set.of(PENDING)),
        PAID("已支付", () -> Set.of(PENDING, PARTIAL_PAID)),
        FULFILLING("履约中", () -> Set.of(PAID)),
        SHIPPED("已发货", () -> Set.of(PAID, FULFILLING)),
        COMPLETED("已完成", () -> Set.of(PAID, FULFILLING, SHIPPED)),
        CANCELLED("已取消", () -> Set.of(PENDING, PARTIAL_PAID)),
        CLOSED("已关闭", () -> Set.of(PENDING, PARTIAL_PAID)),
        REFUNDING("退款中", () -> Set.of(PAID, FULFILLING, SHIPPED, COMPLETED)),
        REFUNDED("已退款", () -> Set.of(REFUNDING)),
        ;

        private final String desc;

        /**
         * 可到达本状态的来源集合，直接作为状态变更的 CAS 前置集合。
         * 空集表示不接受动作直接推进（PENDING 只由建单产生，REFUNDED 由退款回写推进）。
         * <p>
         * 与 PayOrder.Status 一致，用 lambda 承载体现在常量上，取值时才构建集合。
         */
        @Getter(AccessLevel.NONE)
        private final Supplier<Set<Status>> prevSupplier;

        /** 上一批可到达状态 */
        public Set<Status> getPrev() {
            return prevSupplier.get();
        }

        /** 是否款项齐备（可发货 / 可履约）；部分支付（PARTIAL_PAID）不计入 */
        public boolean isPaid() {
            return this == PAID || this == FULFILLING || this == SHIPPED || this == COMPLETED
                    || this == REFUNDING || this == REFUNDED;
        }

        /** 是否已收到过款项（含部分支付）：取消 / 关闭前需先走退款流程 */
        public boolean hasPaid() {
            return this == PARTIAL_PAID || isPaid();
        }

        /** 是否待付款（未付或未付齐）：允许继续支付 / 补尾款，超时则关闭 */
        public boolean isWaitPay() {
            return this == PENDING || this == PARTIAL_PAID;
        }

        /** 是否终态（终态订单不再接受支付 / 发货 / 取消等动作） */
        public boolean isFinal() {
            return this == COMPLETED || this == CANCELLED || this == CLOSED || this == REFUNDED;
        }
    }

    /**
     * 支付状态（订单维度的汇总口径，单笔支付明细见 {@link OrderPayment}）。
     */
    @Getter
    @AllArgsConstructor
    public enum PayStatus {
        UNPAID("未支付"),
        PARTIAL("部分支付"),
        PAID("已支付"),
        PARTIAL_REFUNDED("部分退款"),
        REFUNDED("已全额退款"),
        ;
        private final String desc;
    }

    /**
     * 交易场景（对齐 pay_order.trade_scene）：线上订单走快递 / 虚拟发货，线下订单走门店自提 / 核销。
     */
    @Getter
    @AllArgsConstructor
    public enum TradeScene {
        ONLINE("线上"),
        OFFLINE("线下门店"),
        ;
        private final String desc;
    }

    /**
     * 履约方式：决定订单怎么交付，与 {@link TradeScene} 正交
     * （线上交易也可以门店自提，线下交易也可能只是到店核销）。
     */
    @Getter
    @AllArgsConstructor
    public enum DeliveryType {
        EXPRESS("快递发货"),
        PICKUP("门店自提"),
        VERIFY("到店核销"),
        VIRTUAL("虚拟发货"),
        ;
        private final String desc;
    }

    /**
     * 下单入口：用户 / 收银员从哪儿下的单，与 {@link Platform}（渠道平台）正交。
     */
    @Getter
    @AllArgsConstructor
    public enum SourceChannel {
        MINI_APP("微信小程序"),
        APP("APP"),
        H5("H5"),
        WEB("网页"),
        POS("线下收银台"),
        ADMIN("后台代客下单"),
        OTHER("其它"),
        ;
        private final String desc;
    }

    /**
     * 币种（对齐 PayOrder.Currency），当前仅支持人民币。
     */
    @Getter
    @AllArgsConstructor
    public enum Currency {
        CNY("人民币"),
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
        RECONCILED(1L << 1, "已对账"),
        ;
        private final long mask;
        private final String desc;
    }
}
