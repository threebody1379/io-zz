package io.zz.ecs.category.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 商品分类主表实体。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "category", autoResultMap = true)
public class Category extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分类名称 */
    private String name;

    /** 父级ID（0 表示顶级分类） */
    private Long parentId;

    /** 祖先链（含自身），分号包裹格式：;1;2; */
    private String idPath;

    /** 排序（数值越小越靠前） */
    private Integer sort;

    /** 分类图标 */
    private String icon;

    /** 状态：ENABLE / DISABLE */
    private String status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        RECOMMEND(1L << 0, "首页推荐"),
        ;
        private final long mask;
        private final String desc;
    }
}
