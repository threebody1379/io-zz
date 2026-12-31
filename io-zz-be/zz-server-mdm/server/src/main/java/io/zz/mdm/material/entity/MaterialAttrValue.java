package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 物料扩展属性值：一个物料同一属性只存一条；多选值以 JSON 数组文本写入 attr_value。
 * 无 tenant_id，靠 material_id 隔离。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_attr_value", autoResultMap = true)
public class MaterialAttrValue extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    private Long attrId;

    /** 属性编码/名称冗余，便于展示与过滤；属性改名时需同步 */
    private String attrCode;

    private String attrName;

    /** 属性值（业务原文，最长 2048）：SELECT 存选项 value；MULTI_SELECT 存 JSON 数组；NUMBER/DATE 存格式化文本 */
    private String attrValue;
}
