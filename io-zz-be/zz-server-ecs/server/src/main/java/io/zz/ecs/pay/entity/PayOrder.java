package io.zz.ecs.pay.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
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
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 支付订单：一次支付请求的资金单据。
 * <p>
 * 状态只能由动作接口驱动（{@code /pay/order/process} 的 PREPAY 下单、MICROPAY 付款码、QUERY 查单、
 * REVERSE 撤销、CLOSE 关单，以及 {@code /pay/callback} 渠道回调）；
 * 建单（CREATE）时快照金额、渠道与支付场景；落库统一走 PayOrderService#upsert（仅内部调用，HTTP 不暴露）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "pay_order", autoResultMap = true)
public class PayOrder extends UpsertEntity {

    /** 支付单号前缀：与 MyBatis-Plus 雪花ID拼接成单号（{@code PAY + IdWorker.getIdStr()}） */
    public static final String PAY_NO_PREFIX = "PAY";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 支付单号（唯一，后端生成） */
    private String payNo;

    /**
     * 业务类型（开放字符串，业务方可传自定义编码，如 ORDER-订单支付 / RECHARGE-充值）。
     * 支付中心不与具体业务解耦，仅做透传与展示。
     */
    private String bizType;

    /** 业务单号（业务侧单据号，如订单号） */
    private String bizNo;

    /** 交易场景：线上 / 线下门店，见 {@link TradeScene} */
    private TradeScene tradeScene;

    /** 支付渠道编码（下单时快照，渠道配置变更不影响历史单；渠道类型等信息按此关联 pay_channel） */
    private String channelCode;

    /**
     * 渠道场景快照（下单时取自渠道配置）：NATIVE 即主扫，
     * 用于按场景统计与选路回溯，渠道配置改场景不影响历史单。
     */
    private PayChannel.Scene payScene;

    /** 门店编码（线下门店必填，用于检索与对账） */
    private String storeNo;

    /** 终端号 / 设备号（线下收银台、自助机） */
    private String terminalNo;

    /** 收银员ID（线下，退款与对账追责用） */
    private Long cashierId;

    /** 会员ID */
    private Long memberId;

    /** 支付标题 */
    private String subject;

    /** 支付描述 */
    private String body;

    /** 应付金额 */
    private BigDecimal amount;

    /** 实付金额（支付成功时由渠道回调金额回填） */
    private BigDecimal paidAmount;

    /** 已退款金额（由退款单累计回写） */
    private BigDecimal refundAmount;

    /** 币种（默认 CNY），见 {@link Currency} */
    private Currency currency;

    /** 支付状态，见 {@link Status} */
    private Status status;

    /** 渠道侧交易号（微信 transaction_id / 支付宝 trade_no） */
    private String channelOrderNo;

    /** 下单客户端IP */
    private String clientIp;

    /** 渠道异步通知地址（为空时使用渠道配置里的 callbackUrl） */
    private String callbackUrl;

    /** 支付过期时间 */
    private LocalDateTime expireTime;

    /** 支付成功时间 */
    private LocalDateTime payTime;

    /** 关闭时间 */
    private LocalDateTime closeTime;

    /** 备注 */
    private String remark;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 支付状态流转（状态机只在枚举里维护，动作侧直接用 {@link #getPrev()} 做 CAS）：
     * <ul>
     *     <li>主扫 / 线上：INIT -> PAYING -> SUCCESS -> PARTIAL_REFUNDED / REFUNDED；</li>
     *     <li>被扫：INIT -> PAYING -> SUCCESS / FAILED / USER_PAYING，USER_PAYING 需轮询查询或等待回调；</li>
     *     <li>INIT / PAYING / USER_PAYING -> CLOSED（USER_PAYING 必须先查单或撤销，不能直接关单）。</li>
     * </ul>
     * 常量按流转方向排列：声明 prev 只能引用已声明的常量，所以目标状态必须排在来源状态之后
     * （同一流转重复执行由 upsert 的幂等规则处理，故不需要 PAYING -> PAYING 这类自环）。
     */
    @Getter
    @AllArgsConstructor
    public enum Status {
        INIT("待支付", Set::of),
        PAYING("支付中", () -> Set.of(INIT)),
        USER_PAYING("用户支付中", () -> Set.of(INIT, PAYING)),
        FAILED("支付失败", () -> Set.of(INIT, PAYING, USER_PAYING)),
        SUCCESS("支付成功", () -> Set.of(INIT, PAYING, USER_PAYING, FAILED)),
        CLOSED("已关闭", () -> Set.of(INIT, PAYING, USER_PAYING)),
        PARTIAL_REFUNDED("部分退款", () -> Set.of(SUCCESS)),
        REFUNDED("已全额退款", () -> Set.of(SUCCESS, PARTIAL_REFUNDED)),
        ;

        private final String desc;

        /**
         * 上一批可到达状态：允许流转到本状态的来源状态，直接作为 upsert 的 CAS 前置集合。
         * 空集表示不接受动作直接推进（INIT 由建单产生、退款态由退款刷新维护）。
         * <p>
         * 用 lambda 承载体现在常量上，取值时才构建集合（状态机只声明、不提前分配）；
         * lambda 不能绕过枚举的常量引用限制，所以声明时仍然只能引用已声明的状态。
         */
        @Getter(AccessLevel.NONE)
        private final Supplier<Set<Status>> prevSupplier;

        /** 上一批可到达状态 */
        public Set<Status> getPrev() {
            return prevSupplier.get();
        }

        /** 是否终态（终态单据不再接受下单 / 关单 / 支付回调） */
        public boolean isFinal() {
            return this == SUCCESS || this == FAILED || this == CLOSED
                    || this == PARTIAL_REFUNDED || this == REFUNDED;
        }

        /** 是否已收到款项（可退款） */
        public boolean isPaid() {
            return this == SUCCESS || this == PARTIAL_REFUNDED || this == REFUNDED;
        }

        /** 是否需要轮询渠道确认最终结果（被扫用户输密中） */
        public boolean isWaitConfirm() {
            return this == USER_PAYING;
        }

        /**
         * 关单允许的来源状态：比 {@link #CLOSED} 的通用来源更严格——
         * 用户支付中渠道可能已扣款，必须先查单确认或撤销，不能直接关单。
         */
        public static Set<Status> closeAllowedFrom() {
            return EnumSet.of(INIT, PAYING);
        }

        /**
         * 撤销允许的来源状态：只作废渠道侧尚未出结果的支付中单据。
         */
        public static Set<Status> reverseAllowedFrom() {
            return EnumSet.of(PAYING, USER_PAYING);
        }
    }

    /**
     * 交易场景。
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
     * 币种：金额一律按该币种最小单位换算后落库，当前仅支持人民币。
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
        RECONCILED(1L << 0, "已对账"),
        ABNORMAL(1L << 1, "异常单"),
        ;
        private final long mask;
        private final String desc;
    }
}
