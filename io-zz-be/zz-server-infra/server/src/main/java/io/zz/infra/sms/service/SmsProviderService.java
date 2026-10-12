package io.zz.infra.sms.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.sms.entity.SmsProvider;
import io.zz.infra.sms.provider.SenderProvider;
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

public interface SmsProviderService {

    IPage<SmsProviderDTO> page(PageReq pageReq);

    List<SmsProviderDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 按供应商编码获取供应商（含可用的 Provider 实例），带缓存
     */
    Optional<SmsProviderVO> getByCode(String code);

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
        SmsProvider.SmsProviderType type;
        @CriteriaField(field = "type", operator = Operator.IN)
        Set<SmsProvider.SmsProviderType> types;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<SmsProvider, Long>> orderByAsc;

        public QueryWrapper<SmsProvider> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, SmsProvider.class);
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
        SmsProvider provider;

        Set<SmsProvider.Feature> enableFeatures;
        Set<SmsProvider.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SmsProviderDTO provider;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SmsProviderDTO extends SmsProvider {

        public Set<SmsProvider.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(SmsProvider.Feature.values(), getFeature());
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SmsProviderVO {
        Long id;
        String name;
        String code;
        SmsProvider.SmsProviderType type;
        SenderProvider provider;
        Map<String, Object> providerConfig;
    }
}
