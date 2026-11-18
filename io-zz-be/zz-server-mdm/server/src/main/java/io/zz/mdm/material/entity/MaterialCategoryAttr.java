package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 分类-属性绑定：未绑定分类的属性全局可用；绑定后在该分类及子树生效。
 * 无 tenant_id，靠 category_id / attr_id 间接隔离。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_category_attr", autoResultMap = true)
public class MaterialCategoryAttr extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long categoryId;

    private Long attrId;

    /** 覆盖属性定义在本分类下的必填设置 */
    private Boolean isRequired;

    private Integer priority;
}
