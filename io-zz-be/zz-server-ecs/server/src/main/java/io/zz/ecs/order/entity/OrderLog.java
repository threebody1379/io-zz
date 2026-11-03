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
 * 订单操作日志：订单全生命周期留痕，只追加不修改（append-only）。
 * <p>
 * 覆盖两类事件：状态流转（{@link #fromStatus} → {@link #toStatus}）与非状态类操作
 * （改价、改地址、备注、补录信息等，两个状态字段为空）。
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

    /** 所属订单ID（order.id） */
    private Long orderId;

    /** 所属订单号（冗余，便于按单号追溯） */
    private String orderNo;

    /** 操作类型，见 {@link Action} */
    private Action action;

    /** 变更前订单状态（非状态类操作为空） */
    private Order.Status fromStatus;

    /** 变更后订单状态（非状态类操作为空） */
    private Order.Status toStatus;

    /** 日志摘要（如「超时未支付自动关闭」「改价 -20.00 元」） */
    private String content;

    /** 日志时间 */
    private LocalDateTime logTime;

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
        ;
        private final String desc;
    }
}
