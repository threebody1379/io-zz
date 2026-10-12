package io.zz.infra.sms.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.sms.entity.SmsTemplate;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.support.redis.limiter.RateLimiter;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface SmsTemplateService {

    IPage<SmsTemplateDTO> page(PageReq pageReq);

    List<SmsTemplateDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 按模板编码获取模板并构建发送频率限流器（带本地缓存 + EntityCoordinate 跨节点失效）
     */
    RateLimitedSmsTemplate getRateLimitedByCode(String code);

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
        SmsTemplate.Status status;
        @CriteriaField
        SmsTemplate.SmsType type;

        /**
         * 是否组装模板引用的供应商信息
         */
        @CriteriaField(ignore = true)
        Boolean needProvider;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<SmsTemplate, Long>> orderByAsc;

        public QueryWrapper<SmsTemplate> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, SmsTemplate.class);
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
        SmsTemplate template;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SmsTemplateDTO template;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SmsTemplateDTO extends SmsTemplate {
        /**
         * 模板引用的短信供应商（code -> provider），仅在 needProvider = true 时返回
         */
        Map<String, SmsProviderService.SmsProviderDTO> providerMap;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RateLimitedSmsTemplate {
        SmsTemplateDTO template;
        RateLimiter rateLimiter;
    }
}
