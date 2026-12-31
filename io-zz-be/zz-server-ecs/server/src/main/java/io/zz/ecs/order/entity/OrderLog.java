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

import java.time.LocalDateTime;

/**
 * 订单 / 售后单操作日志：全生命周期留痕，只追加不修改（append-only）。
 * <p>
 * 归属由 {@link #refType} + {@link #refId} 标识：订单日志 {@code ORDER + order.id}，
 * 售后单日志 {@code AFTER_SALE + order_after_sale.id}；{@link #orderId} / {@link #orderNo}
 * 冗余关联订单，便于按订单一次查到主单及其售后单的全部日志。
 * <p>
 * 覆盖两类事件：状态流转（{@link #fromStatus} → {@link #toStatus}）与非状态类操作
 * （改价、改地址、备注、补录信息等，两个状态字段为空）。售后单状态与订单状态不同，
 * 售后日志的两个状态字段留空，状态变化写入 {@link #content}。
 * <p>
 * 操作人取基类 {@code creator} / {@code creatorId}，不重复声明；基类的
 * {@code modifier} / {@code modifyTime} 仅为表结构统一保留，写入后不再更新。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_log", autoResultMap = true)
public class OrderLog extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属单据类型，见 {@link RefType} */
    private RefType refType;

    /** 归属单据ID（order.id / order_after_sale.id） */
    private Long refId;

    /** 关联订单ID（order.id；售后单日志也一并冗余，便于按订单检索） */
    private Long orderId;

    /** 关联订单号（冗余，便于按单号追溯） */
    private String orderNo;

    /** 操作类型，见 {@link Action} */
    private Action action;

    /** 变更前订单状态（非状态类操作、售后单日志为空） */
    private Order.Status fromStatus;

    /** 变更后订单状态（非状态类操作、售后单日志为空） */
    private Order.Status toStatus;

    /** 日志摘要（如「超时未支付自动关闭」「改价 -20.00 元」） */
    private String content;

    /** 日志时间 */
    private LocalDateTime logTime;

    /**
     * 归属单据类型（与数据库 {@code ref_type} 列值一致，存枚举名）。
     */
    @Getter
    @AllArgsConstructor
    public enum RefType {
        ORDER("订单"),
        AFTER_SALE("售后单"),
        ;
        private final String desc;
    }

    /**
     * 操作类型：状态动作 + 非状态类操作，新增动作只加枚举项，不改表结构。
     */
    @Getter
    @AllArgsConstructor
    public enum Action {
        CREATE("创建订单"),
        PAY("支付回写"),
        CANCEL("取消订单"),
        CLOSE("关闭订单"),
        SHIP("发货"),
        CONFIRM("确认收货"),
        COMPLETE("订单完成"),
        REFUND("退款回写"),
        VERIFY("核销"),
        UPDATE("信息变更"),
        REMARK("备注"),
        // —— 售后单动作 ——
        AFTER_SALE_APPLY("申请售后"),
        APPROVE("售后审核通过"),
        REJECT("售后审核拒绝"),
        RETURN_SHIP("买家寄回"),
        RETURN_RECEIVE("确认收到退货"),
        EXCHANGE_SEND("换货发货"),
        AFTER_SALE_CLOSE("售后关闭"),
        AFTER_SALE_COMPLETE("售后完成"),
        ;
        private final String desc;
    }
}
