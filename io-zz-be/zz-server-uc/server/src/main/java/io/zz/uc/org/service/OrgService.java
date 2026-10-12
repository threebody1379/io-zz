package io.zz.uc.org.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.uc.org.entity.Org;
import io.zz.uc.permission.entity.Resource;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 组织部门Service
 */
public interface OrgService {

    IPage<OrgDTO> page(PageReq pageReq);

    List<OrgDTO> list(ListReq listReq);

    List<OrgTreeNodeDTO> tree(TreeReq treeReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String name;
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        String code;
        Long parentId;
        Integer priority;
        EnableEnum status;

        @CriteriaField(ignore = true)
        Boolean needParent;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Org, ?>> orderByAsc;

        public QueryWrapper<Org> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Org.class);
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
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class TreeReq extends ListReq {
        @CriteriaField(ignore = true)
        Long rootId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Org org;
        WebOperator operator;
        String scene;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        OrgDTO org;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OrgDTO extends Org {
        private OrgDTO parent;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class OrgTreeNodeDTO extends Resource implements TreeUtils.TreeNode<OrgTreeNodeDTO, Long> {
        private List<OrgTreeNodeDTO> children;
    }
}
