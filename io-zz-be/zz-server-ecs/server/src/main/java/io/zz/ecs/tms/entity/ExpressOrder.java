package io.zz.ecs.tms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.mysql.MybatisPlusConverterUtils;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 物流单：一次发货的单据视图，需要租户隔离，表为 {@code tms_express_order}。
 * <p>
 * 单号由后端生成（{@code EO + 雪花ID}）且创建后不可变；{@link #supplierId} 指向承运商档案，
 * 不冗余编码；{@link #orderId} / {@link #orderNo} 只用于关联电商订单，不反向改写订单状态。
 * 收发货信息是发货时快照，收货电话加密存储。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tms_express_order", autoResultMap = true)
public class ExpressOrder extends UpsertTenantEntity {

    /** 物流单号前缀：与 MyBatis-Plus 雪花ID拼接成单号 */
    public static final String EXPRESS_ORDER_NO_PREFIX = "EO";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 物流单号（唯一，后端生成；创建后不可变） */
    private String expressOrderNo;

    /** 物流供应商ID（tms_supplier.id） */
    private Long supplierId;

    /** 承运商运单号 */
    private String trackingNo;

    /** 关联订单ID（order.id） */
    private Long orderId;

    /** 关联订单号（冗余，便于按订单号直接查物流单） */
    private String orderNo;

    /** 物流状态，见 {@link Status} */
    private Status status;

    /** 发货人 */
    private String senderName;

    /** 发货电话 */
    private String senderPhone;

    /** 发货地址 */
    private String senderAddress;

    /** 收货人 */
    private String receiverName;

    /** 收货电话（加密存储） */
    @EncryptField
    private String receiverPhone;

    /** 收货地址 */
    private String receiverAddress;

    /** 包裹件数 */
    private Integer quantity;

    /** 计费重量（kg） */
    private BigDecimal weight;

    /** 运费 */
    private BigDecimal freightAmount;

    /** 发货时间 */
    private LocalDateTime shipTime;

    /** 送达 / 签收时间 */
    private LocalDateTime deliveryTime;

    /** 备注 */
    private String remark;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 属性名 → 列名（仅允许本实体字段，避免任意列名拼接入 SQL）。
     */
    public static String columnOf(String property) {
        String column = MybatisPlusConverterUtils.getFieldMapping(ExpressOrder.class).get(property);
        Zssert.checkNonNull(column, "不支持置空的字段[" + property + "]");
        return column;
    }

    /**
     * 物流状态：待发货 → 运输中 → 已送达 → 已签收，任意阶段可置异常或取消。
     */
    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待发货"),
        IN_TRANSIT("运输中"),
        DELIVERED("已送达"),
        SIGNED("已签收"),
        EXCEPTION("异常"),
        CANCELLED("已取消"),
        ;
        private final String desc;
    }
}
