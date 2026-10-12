package io.zz.infra.email.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.email.entity.EmailRule;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.support.redis.limiter.RateLimiter;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface EmailRuleService {

    IPage<EmailRuleDTO> page(PageReq pageReq);

    List<EmailRuleDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 按规则编码获取规则并构建发送频率限流器（带本地缓存 + EntityCoordinate 跨节点失效）
     */
    RateLimitedEmailRule getRateLimitedByCode(String code);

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
        String providerCode;
        @CriteriaField
        String contentBuilder;
        @CriteriaField
        EmailRule.Status status;

        @CriteriaField(ignore = true)
        Boolean needProvider;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<EmailRule, Long>> orderByAsc;

        public QueryWrapper<EmailRule> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, EmailRule.class);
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
        EmailRule rule;

        Set<EmailRule.Feature> enableFeatures;
        Set<EmailRule.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        EmailRuleDTO rule;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class EmailRuleDTO extends EmailRule {
        /**
         * 关联的邮件供应商，仅在 needProvider = true 时返回
         */
        EmailProviderService.EmailProviderDTO provider;

        public Set<EmailRule.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(EmailRule.Feature.values(), getFeature());
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RateLimitedEmailRule {
        EmailRuleDTO rule;
        RateLimiter rateLimiter;
    }
}
