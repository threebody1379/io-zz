package io.zz.infra.captcha.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.captcha.entity.CaptchaRule;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.support.redis.limiter.RateLimiter;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 验证码规则：定义某个业务场景下验证码的发送通道、位数、有效期等。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface CaptchaRuleService {

    IPage<CaptchaRuleDTO> page(PageReq pageReq);

    List<CaptchaRuleDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    RateLimitedCaptchaRule getRatelLimitedByCode(String code);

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
        String code;
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;
        CaptchaRule.Type type;
        @CriteriaField(field = "type", operator = Operator.IN)
        Set<CaptchaRule.Type> types;
        String templateCode;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<CaptchaRule, Long>> orderByAsc;

        public QueryWrapper<CaptchaRule> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, CaptchaRule.class);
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
        CaptchaRule rule;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        CaptchaRuleDTO rule;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class CaptchaRuleDTO extends CaptchaRule {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RateLimitedCaptchaRule {
        CaptchaRuleDTO rule;
        RateLimiter rateLimiter;
    }
}
