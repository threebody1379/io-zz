package io.zz.member.coupon.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.entity.MemberCoupon;
import io.zz.member.coupon.processor.ShipProcessor;
import io.zz.member.coupon.processor.UseProcessor;
import io.zz.member.core.service.MemberLogService;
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
 * 会员优惠券服务：券实例的增改查统计、按模板发放与核销。
 * 发放 / 核销按券类型分发处理器，幂等与留痕统一在入口处理。
 */
public interface MemberCouponService {

    IPage<MemberCouponDTO> page(PageReq pageReq);

    List<MemberCouponDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组。
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 优惠券发放入口：加载启用的模板 -> 校验发行量 / 会员限领 -> 按类型分发 {@link ShipProcessor}
     * -> 生成会员券实例并累加模板已发放数量。相同来源单号重复发放直接返回已有券。
     */
    ShipProcessor.ShipResult ship(ShipReq req);

    /**
     * 优惠券核销入口：按 {@code bizNo} 幂等 -> 行锁加载券 -> 校验状态 / 有效期
     * -> 分发 {@link UseProcessor} 推进状态 -> 写 member_log（action=USE）。
     * 同一 {@code bizNo} 重复提交直接返回首次结果，不会重复核销。
     */
    UseProcessor.UseResult use(UseReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ShipReq {
        /** 接收优惠券的会员ID */
        Long memberId;
        /** 优惠券模板ID */
        Long templateId;
        /** 发放来源（为空按后台发放） */
        MemberCoupon.Source source;
        /** 来源单号（如活动号、领取单号，用于发放幂等与追溯） */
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
        /** 核销业务单号（必填、唯一，调用方生成的幂等键） */
        String bizNo;
        /** 券实例ID（与 code 二选一，ID 优先） */
        Long couponId;
        /** 券码（核销凭证码） */
        String code;
        /** 核销关联订单号（必填） */
        String orderNo;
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
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long memberId;
        @CriteriaField(field = "memberId", operator = Operator.IN)
        Set<Long> memberIds;
        Long templateId;
        @CriteriaField(field = "templateId", operator = Operator.IN)
        Set<Long> templateIds;
        String code;
        CouponTemplate.Type type;
        MemberCoupon.Source source;
        String sourceNo;
        MemberCoupon.Status status;
        String orderNo;

        // 是否装配关联的优惠券模板（默认关闭，按需开启）
        @CriteriaField(ignore = true)
        Boolean needTemplate;
        // 是否装配该券的变更日志（member_log，默认关闭，按需开启）
        @CriteriaField(ignore = true)
        Boolean needLogs;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<MemberCoupon, Long>> orderByAsc;

        public QueryWrapper<MemberCoupon> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MemberCoupon.class);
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
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        MemberCoupon coupon;
        /**
         * 需要显式置空的字段（Java 属性名，如 {@code expireTime}）。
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
        MemberCouponDTO coupon;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberCouponDTO extends MemberCoupon {
        /** 关联的优惠券模板（仅 needTemplate=true 时装配） */
        private CouponTemplate template;

        /** 变更日志（仅 needLogs=true 时装配，按日志 ID 升序形成时间线） */
        private List<MemberLogService.MemberLogDTO> logs;
    }
}
