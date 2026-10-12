package io.zz.infra.email.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.email.entity.EmailProvider;
import io.zz.infra.email.provider.Provider;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface EmailProviderService {

    IPage<EmailProviderDTO> page(PageReq pageReq);

    List<EmailProviderDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    Optional<EmailProviderVO> getByCode(String code);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        @CriteriaField
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        @CriteriaField
        String code;
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;
        @CriteriaField
        String bean;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<EmailProvider, Long>> orderByAsc;

        public QueryWrapper<EmailProvider> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, EmailProvider.class);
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
        EmailProvider provider;

        Set<EmailProvider.Feature> enableFeatures;
        Set<EmailProvider.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        EmailProviderDTO provider;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class EmailProviderDTO extends EmailProvider {

        public Set<EmailProvider.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(EmailProvider.Feature.values(), getFeature());
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class EmailProviderVO {
        private Long id;

        private String name;

        private String code;

        private Provider provider;

        private Map<String, Object> providerConfig;
    }
}
