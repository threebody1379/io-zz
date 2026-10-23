package io.zz.uc.org.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.uc.org.entity.Org;
import io.zz.uc.user.service.UserService;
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
        /**
         * 是否回填部门主管（leader 字段）
         */
        @CriteriaField(ignore = true)
        Boolean needLeader;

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

        /**
         * 根据rootId 查询该root的子孙或者祖先
         */
        @CriteriaField(ignore = true)
        TreeDirectionEnum direction;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Org org;
        WebOperator operator;
        String scene;
        /**
         * 需要显式置空的字段（Java 属性名，如 {@code leaderId}）
         * <p>
         * updateById 默认忽略 null 字段，前端把字段更新为 null 时通过该属性声明，后端转列名后单独 update。
         */
        List<String> updateNullFields;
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
        /**
         * 部门主管（needLeader=true 时按 leader_id 回填，直接返回用户信息）
         */
        private UserService.UserDTO leader;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OrgTreeNodeDTO extends OrgDTO implements TreeUtils.TreeNode<OrgTreeNodeDTO, Long> {
        private List<OrgTreeNodeDTO> children;
    }
}
