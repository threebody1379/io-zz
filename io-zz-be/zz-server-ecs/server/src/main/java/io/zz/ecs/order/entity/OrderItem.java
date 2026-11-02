package io.zz.ecs.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 订单明细：订单行，一个订单至少一行。
 * <p>
 * 商品信息全部为下单时快照（商品改名、改价不影响历史订单）；
 * 优惠按行分摊后写入 {@link #discountAmount}，实付口径 {@link #payAmount} = amount - discountAmount。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_item", autoResultMap = true)
public class OrderItem extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属订单ID（order.id） */
    private Long orderId;

    /** 所属订单号（冗余，便于按单号直接查明细） */
    private String orderNo;

    /** 商品SKU ID（goods_sku.id；0 表示下单时商品未同步） */
    private Long skuId;

    /** 商品SPU ID（goods_spu.id；冗余，便于按商品聚合统计） */
    private Long spuId;

    /** 商品名称（下单时快照，对齐 goods_sku.name） */
    private String productName;

    /** SKU 编码（下单时快照，对齐 goods_sku.code） */
    private String skuCode;

    /** 商品图片（下单时快照） */
    private String image;

    /** 规格描述（下单时快照，如「颜色:黑;尺码:XL」） */
    private String spec;

    /** 计量单位 */
    private String unit;

    /** 单价（下单时快照） */
    private BigDecimal price;

    /** 购买数量 */
    private Integer quantity;

    /** 小计金额 = price × quantity */
    private BigDecimal amount;

    /** 分摊到本行的优惠金额 */
    private BigDecimal discountAmount;

    /** 本行实付金额 = amount - discountAmount */
    private BigDecimal payAmount;

    /** 本行已退金额 */
    private BigDecimal refundAmount;

    /** 使用开始日期（酒店入住日 / 出行日 / 门票有效期起，实物订单为空） */
    private LocalDate startDate;

    /** 使用结束日期（离店日 / 返程日 / 门票有效期止，实物订单为空） */
    private LocalDate endDate;

    /** 备注 */
    private String remark;
}
