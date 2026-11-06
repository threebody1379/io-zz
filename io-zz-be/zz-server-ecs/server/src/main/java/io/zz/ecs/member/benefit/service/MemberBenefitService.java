package io.zz.ecs.member.benefit.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.benefit.processor.ShipProcessor;
import io.zz.ecs.member.benefit.processor.UseProcessor;
import io.zz.ecs.member.core.service.MemberLogService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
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

    /**
     * 权益发放入口：加载启用的规则 -> 按规则类型分发 {@link ShipProcessor} -> 生成会员权益实例。
     * 相同来源单号的重复发放直接返回已有权益，不重复发放。
     */
    ShipProcessor.ShipResult ship(ShipReq req);

    /**
     * 权益核销入口：按 {@code bizNo} 幂等 -> 行锁加载权益 -> 校验状态 / 有效期 / 剩余次数
     * -> 分发 {@link UseProcessor} 扣减次数 -> 写 {@code member_log}（action=USE，eventId 承载 bizNo 幂等）。
     * 核销凭证码即 {@code member_benefit.code}；重复提交同一 {@code bizNo} 直接返回首次结果，
     * 不会重复扣减次数。核销不改变订单履约状态（权益交付在发放时即已完成）。
     */
    UseProcessor.UseResult use(UseReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ShipReq {
        /** 接收权益的会员ID */
        Long memberId;
        /** 权益规则ID */
        Long ruleId;
        /** 发放来源（为空按手动发放） */
        MemberBenefit.Source source;
        /** 来源单号（如活动号、等级变更单号，用于发放幂等与追溯） */
        String sourceNo;
        /** 发放时间（为空取当前时间） */
        LocalDateTime grantTime;
        String summary;
        String remark;
        /** 操作人（为空按系统发放） */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UseReq {
        /** 核销业务单号（必填、唯一，调用方生成的幂等键，如门店核销流水号） */
        String bizNo;
        /** 权益实例ID（与 code 二选一，ID 优先） */
        Long benefitId;
        /** 权益实例编码（核销凭证码） */
        String code;
        /** 本次核销次数（为空按 1 次） */
        Integer count;
        /** 核销门店ID */
        Long storeId;
        String summary;
        String remark;
        /** 操作人（由 Controller 注入，不允许请求体传入） */
        WebOperator operator;
    }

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
