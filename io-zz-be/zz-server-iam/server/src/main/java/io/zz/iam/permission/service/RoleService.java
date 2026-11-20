package io.zz.iam.permission.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.iam.permission.entity.Resource;
import io.zz.iam.permission.entity.Role;
import io.zz.iam.account.service.AccountService;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色Service
 */
public interface RoleService {

    IPage<RoleDTO> page(PageReq pageReq);

    List<RoleDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    List<RoleTreeNodeDTO> tree(TreeReq treeReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 根据账户绑定的角色id向上通过tree查找（支持多个账户），key 为 accountId
     */
    Map<Long, List<Role>> listAccountRoles(Set<Long> accountIds);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long parentId;
        String name;
        String code;
        EnableEnum status;
        DataScopeEnum dataScope;

        @CriteriaField(ignore = true)
        Boolean needResourceIds;
        @CriteriaField(ignore = true)
        Boolean needResources;
        /**
         * 是否回填角色下的账户（accounts 字段）
         */
        @CriteriaField(ignore = true)
        Boolean needAccounts;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Role, ?>> orderByAsc;

        public QueryWrapper<Role> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Role.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Role role;
        /**
         * 资源ID集合, 全量替换
         */
        List<Long> resourceIds;
        /**
         * 需要开启的特性（基于现有值叠加）
         */
        Set<Role.Feature> enableFeatures;
        /**
         * 需要关闭的特性（基于现有值移除）
         */
        Set<Role.Feature> disableFeatures;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        RoleDTO role;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class RoleDTO extends Role {
        /**
         * 资源ID集合
         */
        List<Long> resourceIds;
        /**
         * 资源列表
         */
        List<Resource> resources;
        /**
         * 子角色列表
         */
        List<RoleDTO> children;
        /**
         * 角色下的账户（needAccounts=true 时回填，直接返回账户信息；仅本角色成员）
         */
        List<AccountService.AccountDTO> accounts;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class RoleTreeNodeDTO extends Role implements TreeUtils.TreeNode<RoleTreeNodeDTO, Long> {
        private List<RoleTreeNodeDTO> children;
    }
}
