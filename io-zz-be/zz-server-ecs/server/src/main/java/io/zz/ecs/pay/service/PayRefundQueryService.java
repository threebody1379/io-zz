package io.zz.ecs.pay.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 支付退款单查询：只读，不发事件、不带操作人。
 * <p>
 * 与 {@link PayRefundService} 分开：只读页面可以只注入本接口，
 * 退款执行（apply / callback）不依赖查询模型。
 */
public interface PayRefundQueryService {

    IPage<PayRefundDTO> page(PageReq pageReq);

    List<PayRefundDTO> list(ListReq listReq);

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    List<Map<String, Object>> stat(StatReq statReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String refundNo;
        Long payOrderId;
        String payNo;
        String bizType;
        String bizNo;
        String channelCode;
        Long memberId;
        PayRefund.Status status;
        @CriteriaField(field = "createTime", operator = Operator.GE)
        LocalDateTime createTimeStart;
        @CriteriaField(field = "createTime", operator = Operator.LE)
        LocalDateTime createTimeEnd;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<PayRefund, Long>> orderByAsc;
        /** 是否回填原支付单（list / page 生效，按 payOrderId 批量查后写入 PayRefundDTO.payOrder） */
        @CriteriaField(ignore = true)
        Boolean needPayOrder;

        public QueryWrapper<PayRefund> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, PayRefund.class);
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
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class PayRefundDTO extends PayRefund {
        /** 原支付单：needPayOrder=true 时由 assemble 批量回填 */
        private PayOrderQueryService.PayOrderDTO payOrder;

        public Set<PayRefund.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(PayRefund.Feature.values(), getFeature());
        }
    }
}
