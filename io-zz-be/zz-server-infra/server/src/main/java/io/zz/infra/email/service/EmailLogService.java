package io.zz.infra.email.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.email.entity.EmailLog;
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

public interface EmailLogService {

    IPage<EmailLogDTO> page(PageReq pageReq);

    List<EmailLogDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        @CriteriaField
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        @CriteriaField
        Long ruleId;
        @CriteriaField(field = "rule_id", operator = Operator.IN)
        Set<Long> ruleIds;
        @CriteriaField
        String ruleCode;
        @CriteriaField(field = "rule_code", operator = Operator.IN)
        Set<String> ruleCodes;

        @CriteriaField
        EmailLog.Status status;
        @CriteriaField(field = "status", operator = Operator.IN)
        Set<EmailLog.Status> statuses;

        @CriteriaField
        String bizType;
        @CriteriaField
        String bizNo;

        @CriteriaField(ignore = true)
        Boolean needRule;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<EmailLog, Long>> orderByAsc;

        public QueryWrapper<EmailLog> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, EmailLog.class);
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
        EmailLog log;

        Set<EmailLog.Feature> enableFeatures;
        Set<EmailLog.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        EmailLogDTO log;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class EmailLogDTO extends EmailLog {
        /**
         * 关联的邮件规则，仅在 needRule = true 时返回
         */
        EmailRuleService.EmailRuleDTO rule;

        public Set<EmailLog.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(EmailLog.Feature.values(), getFeature());
        }
    }
}
