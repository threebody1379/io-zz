package io.zz.agent.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.model.entity.Model;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 凭证模型。
 */
public interface ModelService {

    IPage<ModelDTO> page(PageReq pageReq);

    List<ModelDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        Long credentialId;

        @CriteriaField(field = "credential_id", operator = Operator.IN)
        Set<Long> credentialIds;

        String code;
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;
        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        Model.Type type;
        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Model, ?>> orderByAsc;

        public QueryWrapper<Model> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Model.class);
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
        Model model;
        Set<Model.Feature> enableFeatures;
        Set<Model.Feature> disableFeatures;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ModelDTO model;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ModelDTO extends Model {

        public Set<Model.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Model.Feature.values(), getFeature());
        }
    }
}
