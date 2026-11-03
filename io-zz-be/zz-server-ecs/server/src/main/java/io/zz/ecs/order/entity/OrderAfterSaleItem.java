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

/**
 * 售后明细：售后单上的商品行，一个售后单至少一行。
 * <p>
 * 商品信息为申请时的快照（商品改名、改价不影响历史售后）；
 * 换货场景下 {@link #exchangeSkuId} / {@link #exchangeQuantity} 描述「换成的目标 SKU 与数量」，
 * 为空表示本行只退不换。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_after_sale_item", autoResultMap = true)
public class OrderAfterSaleItem extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属售后单ID（order_after_sale.id） */
    private Long afterSaleId;

    /** 所属售后单号（冗余，便于按单号查明细） */
    private String afterSaleNo;

    /** 关联订单ID（order.id，冗余） */
    private Long orderId;

    /** 关联订单号（冗余） */
    private String orderNo;

    /** 关联订单明细ID（order_item.id） */
    private Long orderItemId;

    /** 商品SKU ID（下单时快照，goods_sku.id） */
    private Long skuId;

    /** 商品SPU ID（下单时快照，goods_spu.id，冗余便于聚合统计） */
    private Long spuId;

    /** 商品名称（下单时快照） */
    private String productName;

    /** SKU 编码（下单时快照） */
    private String skuCode;

    /** 商品图片（下单时快照） */
    private String image;

    /** 规格描述（下单时快照，如「颜色:黑;尺码:XL」） */
    private String spec;

    /** 单价（下单时快照） */
    private BigDecimal price;

    /** 申请售后数量（退 / 换的数量，<= 原订单行数量） */
    private Integer quantity;

    /** 本行退款金额（仅退款 / 退货退款有值；换货为 0） */
    private BigDecimal refundAmount;

    /** 换货目标 SKU ID（为空表示本行只退不换） */
    private Long exchangeSkuId;

    /** 换货目标数量（exchangeSkuId 非空时有效） */
    private Integer exchangeQuantity;

    /** 备注 */
    private String remark;
}
