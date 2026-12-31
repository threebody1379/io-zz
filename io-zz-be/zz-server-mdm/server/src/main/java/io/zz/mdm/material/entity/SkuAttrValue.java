package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * SKU 扩展属性值：一个 SKU 同一属性只存一条；多选值以 JSON 数组文本写入 attrValue。
 * 无 tenant_id，靠 sku_id 隔离，随 SKU upsert 全量覆盖。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_sku_attr_value", autoResultMap = true)
public class SkuAttrValue extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long skuId;

    private Long attrId;

    /** 属性编码/名称冗余，便于展示与过滤；属性改名时需同步 */
    private String attrCode;

    private String attrName;

    /** SELECT 存选项 value；MULTI_SELECT 存 JSON 数组；NUMBER/DATE 存格式化文本 */
    private String attrValue;
}
