package io.zz.infra.captcha.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.captcha.entity.Captcha;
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
 * 验证码记录：查询/维护已下发的验证码（由业务侧校验/置状态）。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface CaptchaService {

    IPage<CaptchaDTO> page(PageReq pageReq);

    List<CaptchaDTO> list(ListReq listReq);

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
        String ruleCode;
        @CriteriaField(field = "rule_code", operator = Operator.IN)
        Set<String> ruleCodes;
        String recipient;
        // 接收方模糊查询：独立属性 + 映射真实列名
        @CriteriaField(field = "recipient", operator = Operator.LIKE)
        String recipientLike;
        Captcha.Status status;
        @CriteriaField(field = "status", operator = Operator.IN)
        Set<Captcha.Status> statuses;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Boolean needRule;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Captcha, Long>> orderByAsc;

        public QueryWrapper<Captcha> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Captcha.class);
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
        Captcha captcha;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        CaptchaDTO captcha;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class CaptchaDTO extends Captcha {
        /**
         * 关联的验证码规则，仅在 needRule = true 时返回
         */
        private CaptchaRuleService.CaptchaRuleDTO rule;
    }
}
