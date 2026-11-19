package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 物料分类（树形）。id_path 分号包裹且含自身，如 ;1;5;；上级创建后不可修改。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_category", autoResultMap = true)
public class MaterialCategory extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_MATERIAL_CATEGORY";

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String name;

    /** 上级分类ID，根节点为 NULL */
    private Long parentId;

    /** 祖先 id 链（分号包裹、含自身） */
    private String idPath;

    private Integer priority;

    private EnableEnum status;
}
