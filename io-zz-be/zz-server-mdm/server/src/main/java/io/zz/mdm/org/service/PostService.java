package io.zz.mdm.org.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.org.domain.Post;
import io.zz.support.common.enums.EnableEnum;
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

import java.util.List;
import java.util.Set;

/** 岗位主数据 Service：page / list / detail / upsert，岗位本身扁平，分类走 md_category(type=POST)。 */
public interface PostService {

    IPage<PostDTO> page(PageReq pageReq);

    List<PostDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 按岗位编码批量查询（跨服务按 code 回显岗位时使用） */
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;

        String code;

        @CriteriaField(field = "code", operator = Operator.LIKE)
        String codeLike;

        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        Long categoryId;

        EnableEnum status;

        /** 关键字：同时匹配 code / name（OR） */
        @CriteriaField(ignore = true)
        String keyword;

        /** 是否装配分类名称 */
        @CriteriaField(ignore = true)
        Boolean needCategory;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Post, ?>> orderByAsc;

        public QueryWrapper<Post> toQueryWrapper() {
            QueryWrapper<Post> wrapper = QueryWrapperHelper.fromBean(this, Post.class);
            if (keyword != null && !keyword.isBlank()) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Post::getCode, kw).or().like(Post::getName, kw));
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
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Post post;
        /** 需要显式置空的实体属性名（如 categoryId） */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        PostDTO post;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class PostDTO extends Post {
        /** needCategory=true 时装配 */
        private Category category;
    }
}
