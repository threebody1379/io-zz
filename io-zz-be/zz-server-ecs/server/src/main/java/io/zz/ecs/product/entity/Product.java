package io.zz.ecs.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 商品（SPU）主表实体。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "product", autoResultMap = true)
public class Product extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 商品名称 */
    private String name;

    /** 所属分类ID */
    private Long categoryId;

    /** 货号（商家自定义编码） */
    private String code;

    /** 售价 */
    private BigDecimal price;

    /** 封面图 URL */
    private String cover;

    /** 商品描述 */
    private String description;

    /** 状态：ENABLE / DISABLE */
    private String status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        HOT(1L << 0, "热销"),
        ;
        private final long mask;
        private final String desc;
    }
}
