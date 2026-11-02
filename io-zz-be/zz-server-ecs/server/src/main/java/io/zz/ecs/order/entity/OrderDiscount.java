package io.zz.ecs.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 订单优惠明细：订单上实际生效的每一笔优惠。
 * <p>
 * 一笔优惠一条记录：整单优惠（优惠券 / 活动 / 手工改价）的 {@link #orderItemId} 为空，
 * 已分摊到行的优惠按行各记一条并回填 {@link #orderItemId}，行金额与
 * {@link OrderItem#getDiscountAmount()} 对得上；
 * 订单主表 {@code discount_amount} = 本表 {@link #amount} 之和。
 * <p>
 * {@link #bearer} 区分优惠由谁承担（平台补贴 / 商家承担），用于结算与对账；
 * {@link #refundAmount} 记录该笔优惠随退款退回的金额。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_discount", autoResultMap = true)
public class OrderDiscount extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属订单ID（order.id） */
    private Long orderId;

    /** 所属订单号（冗余，便于按单号查优惠） */
    private String orderNo;

    /** 归属订单行ID（order_item.id；为空表示整单优惠，未分摊到行） */
    private Long orderItemId;

    /** 优惠类型，见 {@link Type} */
    private Type type;

    /** 优惠承担方，见 {@link Bearer} */
    private Bearer bearer;

    /** 优惠标识（券码 / 活动ID / 平台优惠ID，原样保留便于回溯） */
    private String code;

    /** 优惠名称（如「满 199 减 30」） */
    private String name;

    /** 优惠金额（正数，实际扣减金额） */
    private BigDecimal amount;

    /** 折扣率（仅折扣类优惠有值，如 0.9000 表示 9 折；满减类为空） */
    private BigDecimal rate;

    /** 该笔优惠已随退款退回的金额 */
    private BigDecimal refundAmount;

    /** 说明 */
    private String description;

    /**
     * 优惠类型。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        COUPON("优惠券"),
        PROMOTION("促销活动"),
        MEMBER_PRICE("会员价"),
        POINT("积分抵扣"),
        FREIGHT("运费减免"),
        MANUAL("手工改价"),
        PLATFORM_SUBSIDY("平台补贴"),
        OTHER("其它"),
        ;
        private final String desc;
    }

    /**
     * 优惠承担方：决定结算时由谁买单。
     */
    @Getter
    @AllArgsConstructor
    public enum Bearer {
        PLATFORM("平台承担"),
        MERCHANT("商家承担"),
        SUPPLIER("供应商承担"),
        OTHER("其它"),
        ;
        private final String desc;
    }
}
