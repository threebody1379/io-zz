package io.zz.ecs.pay.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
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
 * 支付退款单：一张支付订单可对应多张退款单，累计退款金额不得超过支付金额。
 * <p>
 * 状态只能由支付单动作驱动（{@code Action.REFUND} 发起退款、{@code Action.REFUND_EXECUTE} 执行退款）
 * 与渠道退款通知（{@code PayRefundService#callback}），内部复用 upsert 落库并广播 UPSERTED 事件；
 * 退款单不对外提供创建 / 更新入口。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "pay_refund", autoResultMap = true)
public class PayRefund extends UpsertTenantEntity {

    /** 退款单号前缀：与 MyBatis-Plus 雪花ID拼接成单号（{@code RFD + IdWorker.getIdStr()}） */
    public static final String REFUND_NO_PREFIX = "RFD";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 退款单号（唯一，后端生成） */
    private String refundNo;

    /** 支付订单ID */
    private Long payOrderId;

    /** 支付单号（冗余，便于展示与检索） */
    private String payNo;

    /** 业务类型（透传支付订单的业务类型） */
    private String bizType;

    /** 业务单号（业务侧的退款单号，如退款申请号） */
    private String bizNo;

    /** 支付渠道编码（下单时快照，渠道类型等信息按此关联 pay_channel） */
    private String channelCode;

    /** 会员ID */
    private Long memberId;

    /** 本次退款金额 */
    private BigDecimal refundAmount;

    /** 原支付订单金额（快照，便于对账） */
    private BigDecimal orderAmount;

    /** 退款原因 */
    private String reason;

    /** 退款状态，见 {@link Status} */
    private Status status;

    /** 渠道退款单号 */
    private String channelRefundNo;

    /** 渠道异步通知地址 */
    private String callbackUrl;

    /** 退款成功时间 */
    private LocalDateTime refundTime;

    /** 备注 */
    private String remark;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 退款状态流转：INIT -> REFUNDING -> SUCCESS / FAILED；INIT -> CLOSED。
     */
    @Getter
    @AllArgsConstructor
    public enum Status {
        INIT("待退款"),
        REFUNDING("退款中"),
        SUCCESS("退款成功"),
        FAILED("退款失败"),
        CLOSED("已关闭"),
        ;

        private final String desc;

        /** 是否终态 */
        public boolean isFinal() {
            return this == SUCCESS || this == FAILED || this == CLOSED;
        }

        /** 是否已成功退款 */
        public boolean isSuccess() {
            return this == SUCCESS;
        }
    }

    /**
     * 特性位。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        RECONCILED(1L << 0, "已对账"),
        ;
        private final long mask;
        private final String desc;
    }
}
