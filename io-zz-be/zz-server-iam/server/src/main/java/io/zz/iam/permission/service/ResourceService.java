package io.zz.iam.permission.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.iam.permission.entity.Resource;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 资源Service
 */
public interface ResourceService {

    IPage<ResourceDTO> page(PageReq pageReq);

    List<ResourceDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    List<ResourceTreeNodeDTO> tree(TreeReq treeReq);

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
        Long parentId;
        Long appId;
        @CriteriaField(field = "appId", operator = Operator.IN)
        Set<Long> appIds;
        Resource.ResourceType resourceType;
        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Resource, ?>> orderByAsc;

        public QueryWrapper<Resource> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Resource.class);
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
        Resource resource;
        /**
         * 需要开启的特性（基于现有值叠加）
         */
        Set<Resource.Feature> enableFeatures;
        /**
         * 需要关闭的特性（基于现有值移除）
         */
        Set<Resource.Feature> disableFeatures;
        WebOperator operator;
        String scene;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ResourceDTO resource;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ResourceDTO extends Resource {
        /**
         * 子资源列表
         */
        List<ResourceDTO> children;

        public Set<Resource.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Resource.Feature.values(), this.getFeature());
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ResourceTreeNodeDTO extends Resource implements TreeUtils.TreeNode<ResourceTreeNodeDTO, Long> {
        private List<ResourceTreeNodeDTO> children;

        public Set<Resource.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Resource.Feature.values(), this.getFeature());
        }
    }
}
