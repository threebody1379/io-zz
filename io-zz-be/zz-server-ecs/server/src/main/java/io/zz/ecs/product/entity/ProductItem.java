package io.zz.ecs.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 商品 SKU 子表实体。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "product_item", autoResultMap = true)
public class ProductItem extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属商品ID（外键） */
    private Long productId;

    /** SKU 编码 */
    private String skuCode;

    /** 规格描述（如 颜色:红;尺寸:L） */
    private String spec;

    /** SKU 价格 */
    private BigDecimal price;

    /** 库存 */
    private Integer stock;

    /** 状态：ENABLE / DISABLE */
    private String status;
}
