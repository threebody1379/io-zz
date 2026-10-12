package io.zz.infra.oss.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.oss.api.OssApi;
import io.zz.infra.oss.entity.OssProvider;
import io.zz.infra.oss.entity.OssProviderBucket;
import io.zz.infra.oss.provider.StorageProvider;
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
import java.util.Map;
import java.util.Set;

/**
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface OssProviderService {

    IPage<OssProviderDTO> page(PageReq pageReq);

    List<OssProviderDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    OssProviderVO getSuitableProvider(String bucketAlias, OssApi.OssProviderType type);

    Map<Long,OssProviderVO> getByBucketIds(Set<Long> bucketIds);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        OssApi.OssProviderType type;
        @CriteriaField(field = "type", operator = Operator.IN)
        Set<OssApi.OssProviderType> types;
        EnableEnum status;

        @CriteriaField(ignore = true)
        Boolean needBuckets;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<OssProvider, Long>> orderByAsc;

        public QueryWrapper<OssProvider> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, OssProvider.class);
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
        OssProvider provider;

        // 特性位改动走 enable/disable，避免调用方直接拼 bit 值
        Set<OssProvider.Feature> enableFeatures;
        Set<OssProvider.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        OssProviderDTO provider;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OssProviderDTO extends OssProvider {

        private List<OssProviderBucket> buckets;

        public Set<OssProvider.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(OssProvider.Feature.values(), getFeature());
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class OssProviderVO {
        Long providerId;
        OssApi.OssProviderType type;
        String endpoint;
        Map<String, Object> config;
        Integer providerPriority;
        Set<OssProvider.Feature> features;

        Long bucketId;
        String bucketName;
        String bucketAlias;
        @Builder.Default
        Set<String> allowSuffix = Set.of();
        @Builder.Default
        Set<String> forbiddenSuffix = Set.of();
        @Builder.Default
        Long limitFileSize = 10240L;
        OssProviderBucket.AlcType alcType;
        Integer providerBucketPriority;
        Set<OssProviderBucket.Feature> bucketFeatures;

        StorageProvider provider;
        String url;
    }
}
