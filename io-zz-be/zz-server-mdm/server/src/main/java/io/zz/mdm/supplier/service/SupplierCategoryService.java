package io.zz.mdm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.supplier.domain.SupplierCategory;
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
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 供应商分类：树形维护；上级创建后不可修改，id_path 含自身。
 * 仅承载层级归属，不提供属性继承或子树汇总。
 */
public interface SupplierCategoryService {

    IPage<SupplierCategoryDTO> page(PageReq pageReq);

    List<SupplierCategoryDTO> list(ListReq listReq);

    /** 按 rootId + direction 取祖先链 / 子树 */
    List<SupplierCategoryTreeNodeDTO> tree(TreeReq treeReq);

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

        /** 关键字：同时匹配 code / name（OR） */
        @CriteriaField(ignore = true)
        String keyword;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<SupplierCategory, Long>> orderByAsc;

        public QueryWrapper<SupplierCategory> toQueryWrapper() {
            QueryWrapper<SupplierCategory> wrapper = QueryWrapperHelper.fromBean(this, SupplierCategory.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(SupplierCategory::getCode, kw)
                        .or().like(SupplierCategory::getName, kw));
            }
            return wrapper;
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
        SupplierCategory category;
        /** 需要显式置空的实体属性名（分类无可置空业务列，传值会直接报错） */
        List<String> updateNullFields;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SupplierCategoryDTO category;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SupplierCategoryDTO extends SupplierCategory {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SupplierCategoryTreeNodeDTO extends SupplierCategory
            implements TreeUtils.TreeNode<SupplierCategoryTreeNodeDTO, Long> {
        private List<SupplierCategoryTreeNodeDTO> children;
    }
}
