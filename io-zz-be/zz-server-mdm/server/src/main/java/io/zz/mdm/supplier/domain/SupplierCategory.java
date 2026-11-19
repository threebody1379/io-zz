package io.zz.mdm.supplier.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 供应商分类字典：树形结构，租户隔离，status 启停，不物理删除。
 * <p>
 * code 租户内唯一，缺省由发号器按场景 MD_SUPPLIER_CATEGORY 生成；被启用的供应商引用时禁止禁用（不做子树级联）。
 * parent_id 指向同一租户内的上级分类，根节点为 NULL 且创建后不可修改；
 * id_path 为分号包裹且含自身的祖先链，如 ;1;5;，由服务层在新增/移动时维护并同步重写子树。
 * 分类树只承载层级归属与展示，不提供属性继承或子树汇总；供应商只挂到具体节点，categoryId 为等值过滤。
 * feature 位首期无登记位。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_supplier_category", autoResultMap = true)
public class SupplierCategory extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_SUPPLIER_CATEGORY";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分类编码：租户内唯一（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    /** 分类名称 */
    private String name;

    /** 上级分类ID，根节点为 NULL；创建后不可修改 */
    private Long parentId;

    /** 祖先id链（分号包裹、含自身），如 ;1;5;；由服务层维护，供 tree 查询与祖先/子孙过滤 */
    private String idPath;

    /** 显示顺序（升序） */
    private Integer priority;

    private EnableEnum status;
}
