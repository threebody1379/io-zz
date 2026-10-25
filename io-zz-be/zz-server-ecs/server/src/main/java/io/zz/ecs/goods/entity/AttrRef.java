package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 商品属性关联值（通用）实体。
 * <p>
 * 属性定义（goods_attr）实际挂到 CATEGORY / SPU / SKU 上的取值：ref_type 标识挂载对象类型，
 * ref_id 为对象主键（如 spu_id / sku_id）；attr_id 关联属性定义，attr_code/attr_name 冗余便于展示；
 * attr_value 存实际值（SELECT/MULTI_SELECT 存选项 code，INPUT 存手工文本）。MULTI_SELECT 一个属性可多行。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_attr_ref", autoResultMap = true)
public class AttrRef extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联对象类型：SPU / SKU / CATEGORY */
    private RefTypeEnum refType;

    /** 关联对象ID（如 spu_id / sku_id） */
    private Long refId;

    /** 属性ID（goods_attr.id） */
    private Long attrId;

    /** 属性编码（冗余，便于查询展示） */
    private String attrCode;

    /** 属性名称（冗余） */
    private String attrName;

    /** 属性值（SELECT/MULTI_SELECT 存选项 code；INPUT 存手工文本） */
    private String attrValue;
}
