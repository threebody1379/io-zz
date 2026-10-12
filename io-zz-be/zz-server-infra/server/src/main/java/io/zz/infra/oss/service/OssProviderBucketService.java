package io.zz.infra.oss.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.oss.entity.OssProviderBucket;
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
 * 对象存储桶配置：与服务商分开维护，前端分别提交。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface OssProviderBucketService {

    IPage<OssProviderBucketDTO> page(PageReq pageReq);

    List<OssProviderBucketDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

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
        Long providerId;
        @CriteriaField(field = "provider_id", operator = Operator.IN)
        Set<Long> providerIds;
        String alias;
        @CriteriaField(field = "alias", operator = Operator.IN)
        Set<String> aliases;
        OssProviderBucket.AlcType alcType;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<OssProviderBucket, Long>> orderByAsc;

        public QueryWrapper<OssProviderBucket> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, OssProviderBucket.class);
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
        OssProviderBucket bucket;

        // 特性位改动走 enable/disable，避免调用方直接拼 bit 值
        Set<OssProviderBucket.Feature> enableFeatures;
        Set<OssProviderBucket.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        OssProviderBucketDTO bucket;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OssProviderBucketDTO extends OssProviderBucket {

        public Set<OssProviderBucket.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(OssProviderBucket.Feature.values(), getFeature());
        }
    }
}
