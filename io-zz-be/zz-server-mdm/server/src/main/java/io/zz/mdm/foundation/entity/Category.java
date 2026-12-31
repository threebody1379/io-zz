package io.zz.mdm.foundation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * MDM 通用分类（树形）：物料 / SKU / 供应商 / 客户 / 店铺 / 岗位共用一张表，由 type 区分，租户隔离。
 * <p>
 * code 租户内按 type 唯一，缺省由发号器按 type 对应场景生成；parent_id 指向同租户同类型的上级，
 * 根节点为 NULL 且创建后不可修改；id_path 为分号包裹且含自身的祖先链，如 ;1;5;，由服务层维护。
 * 分类只承载层级归属，不绑定扩展属性、不做子树汇总；CRUD 统一在 foundation 的 CategoryService。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_category", autoResultMap = true)
public class Category extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分类编码：租户内按 type 唯一，未传时由发号器生成 */
    private String code;

    /** 分类名称 */
    private String name;

    /** 分类类型：决定发号场景、引用校验与树隔离 */
    private CategoryType type;

    /** 上级分类ID，根节点为 NULL；创建后不可修改，且必须与本节点同类型 */
    private Long parentId;

    /** 祖先 id 链（分号包裹、含自身），如 ;1;5;；由服务层维护 */
    private String idPath;

    /** 显示顺序（升序） */
    private Integer priority;

    private EnableEnum status;

    /**
     * 分类类型：物料 / SKU / 供应商 / 客户 / 店铺 / 岗位分类共用 md_category，type 列存枚举名。
     * seqnoScene 保留各域自己的发号场景，编码前缀不随共用改变。
     */
    @Getter
    @AllArgsConstructor
    public enum CategoryType {
        MATERIAL("物料分类", "MD_MATERIAL_CATEGORY"),
        SKU("SKU分类", "MD_SKU_CATEGORY"),
        SUPPLIER("供应商分类", "MD_SUPPLIER_CATEGORY"),
        CUSTOMER("客户分类", "MD_CUSTOMER_CATEGORY"),
        STORE("店铺分类", "MD_STORE_CATEGORY"),
        POST("岗位分类", "MD_POST_CATEGORY"),
        ;

        private final String desc;

        private final String seqnoScene;
    }
}
