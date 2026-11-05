package io.zz.ecs.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.support.common.enums.Currency;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单支付：订单维度的一笔成功收款记录。
 * <p>
 * 一个订单可以有多条（定金 + 尾款、组合支付如「微信 + 余额」），
 * 每条对应支付中心的一笔支付单（{@link #payNo} 对齐 {@code pay_order.pay_no}），
 * 订单主表的 {@code paid_amount} / {@code pay_status} 由本表汇总回写。
 * <p>
 * 只落成功收款（{@link Status#SUCCESS} 起）：未支付、支付中、失败、关闭等过程态全部留在支付中心
 * （{@code pay_order} / {@code pay_request_log}），本表不重复留痕；
 * 退款单据同样由支付中心维护，{@link #refundAmount} 只做本笔的累计口径。
 * <p>
 * 付款人不落本表：会员维度取 {@code order.member_id}，渠道侧付款人按 {@link #payNo} 关联
 * {@code pay_order.member_id}，避免同一订单下重复冗余。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_payment", autoResultMap = true)
public class OrderPayment extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属订单ID（order.id） */
    private Long orderId;

    /** 所属订单号（冗余，便于按单号查支付） */
    private String orderNo;

    /** 支付单号（支付中心 pay_order.pay_no，唯一） */
    private String payNo;

    /** 支付渠道类型，见 {@link ChannelType}（对齐 pay_channel.type） */
    private ChannelType channelType;

    /** 支付渠道编码（收款时的渠道配置快照，对齐 pay_channel.code / pay_order.channel_code，如 wxpay-mini） */
    private String channelCode;

    /** 渠道支付场景快照（对齐 pay_order.pay_scene，如 MINI 小程序 / MICRO_PAY 付款码） */
    private PayChannel.Scene payScene;

    /** 商户ID快照（merchant.id，对齐 pay_order.merchant_id；归属 / 结算主体） */
    private Long merchantId;

    /** 门店ID快照（merchant_store.id，对齐 pay_order.store_id；线上订单为空） */
    private Long storeId;

    /** 支付方式，见 {@link PayMethod}（组合支付时按方式拆多条） */
    private PayMethod payMethod;

    /** 支付状态，见 {@link Status} */
    private Status status;

    /** 支付金额 */
    private BigDecimal amount;

    /** 本笔支付已退金额 */
    private BigDecimal refundAmount;

    /** 币种（默认 CNY，对齐 pay_order.currency） */
    private Currency currency;

    /** 渠道侧交易号（微信 transaction_id / 支付宝 trade_no，对齐 pay_order.channel_order_no） */
    private String channelOrderNo;

    /** 支付成功时间 */
    private LocalDateTime payTime;

    /** 备注 */
    private String remark;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 支付渠道类型（对齐 {@code pay_channel.type}）：只区分外部渠道大类，
     * 具体渠道配置（如 wxpay-mini / alipay-app）由 {@link #channelCode} 快照，可按 {@link #payNo} 回溯支付单。
     */
    @Getter
    @AllArgsConstructor
    public enum ChannelType {
        WECHAT("微信支付"),
        ALIPAY("支付宝"),
        UNIONPAY("银联支付"),
        MOCK("模拟支付（本地联调）"),
        CASH("现金支付（门店现结）"),
        ;
        private final String desc;
    }

    /**
     * 支付方式：渠道支付与账户类支付（余额 / 积分）共用一张表，组合支付按方式拆行。
     */
    @Getter
    @AllArgsConstructor
    public enum PayMethod {
        WECHAT("微信支付"),
        ALIPAY("支付宝"),
        UNIONPAY("银联"),
        BANK_CARD("银行卡"),
        BALANCE("账户余额"),
        POINT("积分抵扣"),
        CASH("现金"),
        OTHER("其它"),
        ;
        private final String desc;
    }

    /**
     * 收款状态：只表达这笔成功收款的退款进度，不存在支付中 / 失败等过程态。
     */
    @Getter
    @AllArgsConstructor
    public enum Status {
        SUCCESS("支付成功"),
        PARTIAL_REFUNDED("部分退款"),
        REFUNDED("已全额退款"),
        ;
        private final String desc;
    }

    /**
     * 特性位。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ABNORMAL(1L << 0, "对账异常"),
        ;
        private final long mask;
        private final String desc;
    }
}
