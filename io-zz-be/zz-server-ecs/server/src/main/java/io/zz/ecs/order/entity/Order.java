package io.zz.ecs.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 订单主表实体。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "`order`", autoResultMap = true)
public class Order extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号（业务唯一） */
    private String orderNo;

    /** 会员ID */
    private Long memberId;

    /** 会员名称（冗余存储，便于展示） */
    private String memberName;

    /** 订单总金额 */
    private BigDecimal totalAmount;

    /** 实付金额 */
    private BigDecimal payAmount;

    /** 订单状态：PENDING / PAID / SHIPPED / COMPLETED / CANCELLED */
    private String orderStatus;

    /** 收货人 */
    private String receiverName;

    /** 收货电话（加密存储） */
    @EncryptField
    private String receiverPhone;

    /** 收货地址 */
    private String receiverAddress;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 订单状态枚举。
     */
    @Getter
    @AllArgsConstructor
    public enum OrderStatus {
        PENDING("PENDING", "待支付"),
        PAID("PAID", "已支付"),
        SHIPPED("SHIPPED", "已发货"),
        COMPLETED("COMPLETED", "已完成"),
        CANCELLED("CANCELLED", "已取消"),
        ;

        private final String code;
        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        INVOICED(1L << 0, "已开票"),
        ;
        private final long mask;
        private final String desc;
    }
}
