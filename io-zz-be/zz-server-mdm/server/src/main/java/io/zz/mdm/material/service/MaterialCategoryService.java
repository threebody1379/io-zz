package io.zz.mdm.material.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.material.entity.MaterialCategory;
import io.zz.mdm.material.entity.MaterialCategoryAttr;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 物料分类：树形维护；上级创建后不可修改，id_path 含自身。
 * 分类-属性绑定作为子表在 upsert 中整体维护（传 attrs 即为全量覆盖）。
 */
public interface MaterialCategoryService {

    IPage<MaterialCategoryDTO> page(PageReq pageReq);

    List<MaterialCategoryDTO> list(ListReq listReq);

    /** 按 rootId + direction 取祖先链 / 子树 */
    List<MaterialCategoryTreeNodeDTO> tree(TreeReq treeReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        Long parentId;

        EnableEnum status;

        /** 是否装配分类下绑定的属性 */
        @CriteriaField(ignore = true)
        Boolean needAttrs;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<MaterialCategory, Long>> orderByAsc;

        public QueryWrapper<MaterialCategory> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MaterialCategory.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    class TreeReq extends ListReq {
        @CriteriaField(ignore = true)
        Long rootId;

        @CriteriaField(ignore = true)
        TreeDirectionEnum direction;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        MaterialCategory category;
        /** 分类下绑定的属性，传 null 表示不修改，传空列表表示清空 */
        List<MaterialCategoryAttr> attrs;
        /** 需要显式置空的实体属性名（分类无可置空业务列，传值会直接报错） */
        List<String> updateNullFields;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        MaterialCategoryDTO category;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MaterialCategoryDTO extends MaterialCategory {
        private List<MaterialCategoryAttr> attrs;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class MaterialCategoryTreeNodeDTO extends MaterialCategory
            implements TreeUtils.TreeNode<MaterialCategoryTreeNodeDTO, Long> {
        private List<MaterialCategoryTreeNodeDTO> children;
        /** 分类下绑定的属性：needAttrs 为 true 时装配 */
        private List<MaterialCategoryAttr> attrs;
    }
}
