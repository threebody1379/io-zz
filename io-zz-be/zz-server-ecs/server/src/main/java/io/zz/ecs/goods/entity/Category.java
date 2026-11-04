package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 商品分类（树形）实体。
 * <p>
 * parentId 指向上级分类（根节点为 null）；idPath 记录祖先 id 链，格式为分号包裹且含自身（如 {@code ;1;5;}）：
 * 子孙范围用 {@code id_path LIKE '%;rootId;%'} 一次命中，祖先链用 {@code TreeUtils.pathToIds} 拆解。
 * 上级分类创建后不可修改，idPath 只在创建时计算一次。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_category", autoResultMap = true)
public class Category extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分类编码（唯一） */
    private String code;

    /** 分类名称 */
    private String name;

    /** 分类图标URL */
    private String icon;

    /** 上级分类ID，根节点为 null */
    private Long parentId;

    /** 祖先id链（分号包裹、含自身），如 ;1;5; */
    private String idPath;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;
}
