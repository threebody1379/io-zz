package io.zz.member.category.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.member.category.entity.MemberCategory;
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
 * 会员分类 CRUD：树形基础数据，parentId / idPath 由服务层维护。
 * 请求/返回模型定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface MemberCategoryService {

    IPage<MemberCategoryDTO> page(PageReq pageReq);

    List<MemberCategoryDTO> list(ListReq listReq);

    /** 按 rootId + direction 取祖先链 / 子树 */
    List<MemberCategoryTreeNodeDTO> tree(TreeReq treeReq);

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
        List<SFunction<MemberCategory, Long>> orderByAsc;

        public QueryWrapper<MemberCategory> toQueryWrapper() {
            QueryWrapper<MemberCategory> wrapper = QueryWrapperHelper.fromBean(this, MemberCategory.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(MemberCategory::getCode, kw)
                        .or().like(MemberCategory::getName, kw));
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
        MemberCategory category;
        /** 分类无可置空业务列，传值会直接报错 */
        List<String> updateNullFields;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        MemberCategoryDTO category;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberCategoryDTO extends MemberCategory {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberCategoryTreeNodeDTO extends MemberCategory
            implements TreeUtils.TreeNode<MemberCategoryTreeNodeDTO, Long> {
        private List<MemberCategoryTreeNodeDTO> children;
    }
}
