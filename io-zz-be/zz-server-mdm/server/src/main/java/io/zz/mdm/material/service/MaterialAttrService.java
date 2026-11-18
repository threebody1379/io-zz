package io.zz.mdm.material.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.material.entity.MaterialAttr.AttrTypeEnum;
import io.zz.mdm.material.entity.MaterialAttr;
import io.zz.support.common.enums.EnableEnum;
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
 * 扩展属性定义主档：不存 category_id，适用范围由分类-属性绑定表达。
 */
public interface MaterialAttrService {

    IPage<MaterialAttrDTO> page(PageReq pageReq);

    List<MaterialAttrDTO> list(ListReq listReq);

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

        AttrTypeEnum type;

        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<MaterialAttr, Long>> orderByAsc;

        public QueryWrapper<MaterialAttr> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MaterialAttr.class);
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
        MaterialAttr attr;
        /** 需要显式置空的实体属性名（仅 options 可置空） */
        List<String> updateNullFields;
        /** 特性位：本次开启（与 disableFeatures 一起按库中旧值叠加） */
        Set<MaterialAttr.Feature> enableFeatures;
        /** 特性位：本次关闭 */
        Set<MaterialAttr.Feature> disableFeatures;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        MaterialAttrDTO attr;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MaterialAttrDTO extends MaterialAttr {
    }
}
