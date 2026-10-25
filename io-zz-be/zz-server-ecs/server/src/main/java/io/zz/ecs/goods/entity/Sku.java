package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 商品 SKU（库存量单位）实体。
 * <p>
 * SKU 是按销售属性组合出的具体可售变体，归属于一个 SPU；分类 / 品牌信息从 SPU 冗余过来。
 * 销售属性取值不落本表，统一存于 {@code goods_attr_ref}（ref_type='SKU', ref_id=sku_id）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_sku", autoResultMap = true)
public class Sku extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** SKU编码（唯一，新增可留空由后端生成） */
    private String code;

    /** SKU名称（含规格，如 iPhone15 黑色 256G） */
    private String name;

    /** 所属SPU ID */
    private Long spuId;

    /** 所属SPU名称（冗余） */
    private String spuName;

    /** 所属分类ID（冗余SPU） */
    private Long categoryId;

    /** 所属分类名称（冗余） */
    private String categoryName;

    /** 所属品牌ID（冗余SPU） */
    private Long brandId;

    /** 所属品牌名称（冗余） */
    private String brandName;

    /** SKU图片URL */
    private String image;

    /** 销售价（元） */
    private BigDecimal price;

    /** 市场价（元，划线价） */
    private BigDecimal marketPrice;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;
}
