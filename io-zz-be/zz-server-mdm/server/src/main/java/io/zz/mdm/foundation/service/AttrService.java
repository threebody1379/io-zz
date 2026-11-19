package io.zz.mdm.foundation.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.foundation.entity.Attr;
import io.zz.mdm.foundation.entity.Attr.AttrType;
import io.zz.mdm.foundation.entity.Attr.ValueType;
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

/**
 * 通用属性定义 CRUD：物料 / 供应商共用，type 由调用方显式传入并在服务层贯穿查询与写入。
 * 属性全局可用，不绑定分类。
 */
public interface AttrService {

    IPage<AttrDTO> page(AttrType type, PageReq pageReq);

    List<AttrDTO> list(AttrType type, ListReq listReq);

    UpsertDTO upsert(AttrType type, UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        /** 属性域（由 Controller 写入并传给服务，不参与查询条件生成） */
        @CriteriaField(ignore = true)
        AttrType type;

        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        ValueType valueType;

        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Attr, Long>> orderByAsc;

        public QueryWrapper<Attr> toQueryWrapper(AttrType type) {
            QueryWrapper<Attr> wrapper = QueryWrapperHelper.fromBean(this, Attr.class);
            wrapper.lambda().eq(Attr::getType, type);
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
        /** 属性域：创建时固定，编辑时不可改 */
        AttrType type;
        Attr attr;
        /** 需要显式置空的实体属性名（仅 valueType 非选项型时 options 可置空） */
        List<String> updateNullFields;
        Set<Attr.Feature> enableFeatures;
        Set<Attr.Feature> disableFeatures;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AttrDTO attr;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AttrDTO extends Attr {
    }
}
