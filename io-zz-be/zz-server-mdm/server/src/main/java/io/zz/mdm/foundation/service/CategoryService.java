package io.zz.mdm.foundation.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 通用分类 CRUD：物料 / 供应商分类共用，type 由调用方显式传入并在服务层贯穿查询与写入。
 * 分类只承载层级归属，不绑定扩展属性、不做子树汇总。
 */
public interface CategoryService {

    IPage<CategoryDTO> page(CategoryType type, PageReq pageReq);

    List<CategoryDTO> list(CategoryType type, ListReq listReq);

    /** 按 rootId + direction 取祖先链 / 子树 */
    List<CategoryTreeNodeDTO> tree(CategoryType type, TreeReq treeReq);

    UpsertDTO upsert(CategoryType type, UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        /** 分类类型（由 Controller 写入并传给服务，不参与查询条件生成） */
        @CriteriaField(ignore = true)
        CategoryType type;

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
        List<SFunction<Category, Long>> orderByAsc;

        public QueryWrapper<Category> toQueryWrapper(CategoryType type) {
            QueryWrapper<Category> wrapper = QueryWrapperHelper.fromBean(this, Category.class);
            wrapper.lambda().eq(Category::getType, type);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Category::getCode, kw)
                        .or().like(Category::getName, kw));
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
        /** 分类类型：创建时固定，编辑时不可改 */
        CategoryType type;
        Category category;
        /** 需要显式置空的实体属性名（分类无可置空业务列，传值会直接报错） */
        List<String> updateNullFields;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        CategoryDTO category;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class CategoryDTO extends Category {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class CategoryTreeNodeDTO extends Category
            implements TreeUtils.TreeNode<CategoryTreeNodeDTO, Long> {
        private List<CategoryTreeNodeDTO> children;
    }
}
