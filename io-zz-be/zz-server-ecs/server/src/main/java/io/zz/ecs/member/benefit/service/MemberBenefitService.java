package io.zz.ecs.member.benefit.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.core.service.MemberLogService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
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
public interface MemberBenefitService {

    IPage<MemberBenefitDTO> page(PageReq pageReq);

    List<MemberBenefitDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long memberId;
        @CriteriaField(field = "memberId", operator = Operator.IN)
        Set<Long> memberIds;
        Long ruleId;
        @CriteriaField(field = "ruleId", operator = Operator.IN)
        Set<Long> ruleIds;
        String code;
        String type;
        MemberBenefit.Source source;
        String sourceNo;
        MemberBenefit.Status status;

        // 是否装配关联的权益规则（默认关闭，按需开启）
        @CriteriaField(ignore = true)
        Boolean needRule;
        // 是否装配该权益的变更日志（member_log，默认关闭，按需开启）
        @CriteriaField(ignore = true)
        Boolean needLogs;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<MemberBenefit, Long>> orderByAsc;

        public QueryWrapper<MemberBenefit> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MemberBenefit.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        MemberBenefit benefit;
        /**
         * 需要显式置空的字段（Java 属性名，如 {@code expireTime}）。
         * updateById 默认忽略 null 字段，前端把字段更新为空时通过该属性声明。
         */
        List<String> updateNullFields;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        MemberBenefitDTO benefit;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberBenefitDTO extends MemberBenefit {
        /** 关联的权益规则（仅 needRule=true 时装配） */
        private MemberBenefitRule rule;

        /** 变更日志（仅 needLogs=true 时装配，按日志 ID 升序形成变更时间线） */
        private List<MemberLogService.MemberLogDTO> logs;
    }
}
