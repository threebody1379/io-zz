package io.zz.mdm.org.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.org.domain.Org;
import io.zz.mdm.org.domain.Post;
import io.zz.iam.account.AccountApi;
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

import java.util.List;
import java.util.Set;

/**
 * 组织主数据 Service：page / list / tree / detail / upsert。
 * 层级由 parent_id + id_path 维护，组织-岗位关联（md_org_post）随 upsert 按 postIds 全量覆盖。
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

        String code;

        @CriteriaField(field = "code", operator = Operator.LIKE)
        String codeLike;

        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        Org.OrgType orgType;

        Long parentId;

        EnableEnum status;

        /** 是否装配岗位列表（needPosts=true 时按 md_org_post 批量回填） */
        @CriteriaField(ignore = true)
        Boolean needPosts;

        /** 是否按 leaderId 装配部门主管用户信息 */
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

        /** 根据 rootId 查询该 root 的子孙或祖先 */
        @CriteriaField(ignore = true)
        TreeDirectionEnum direction;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Org org;
        /** 组织下岗位 ID：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<Long> postIds;
        /** 需要显式置空的实体属性名（Java 属性名，如 leaderId / categoryId 等） */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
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
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OrgDTO extends Org {
        /** needPosts=true 时装配 */
        private List<Post> posts;
        /** needLeader=true 时按 leaderId 装配（仅 id / username / nickName） */
        private AccountApi.AccountVO leader;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OrgTreeNodeDTO extends OrgDTO implements TreeUtils.TreeNode<OrgTreeNodeDTO, Long> {
        private List<OrgTreeNodeDTO> children;
    }
}
