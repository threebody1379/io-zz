package io.zz.ecs.pay.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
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
 * 支付订单查询：只读，不发事件、不带操作人。
 * <p>
 * 与 {@link PayOrderService} 分开：只读页面 / 任务可以只注入本接口，
 * 写操作（建单 / 下单 / 关单 / 回调）不依赖查询模型。
 */
public interface PayOrderQueryService {

    IPage<PayOrderDTO> page(PageReq pageReq);

    List<PayOrderDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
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
        String payNo;
        String bizType;
        String bizNo;
        Long memberId;
        String channelCode;
        PayOrder.TradeScene tradeScene;
        PayChannel.Scene payScene;
        Long merchantId;
        Long storeId;
        String terminalNo;
        Long cashierId;
        PayOrder.Status status;
        /** 多状态筛选（与 status 互斥，同时传会取交集而查不到数据） */
        @CriteriaField(field = "status", operator = Operator.IN)
        Set<PayOrder.Status> statuses;
        @CriteriaField(field = "createTime", operator = Operator.GE)
        LocalDateTime createTimeStart;
        @CriteriaField(field = "createTime", operator = Operator.LE)
        LocalDateTime createTimeEnd;
        /** 过期时间晚于该时刻（用于排除已过期单据；NULL 不参与比较） */
        @CriteriaField(field = "expireTime", operator = Operator.GT)
        LocalDateTime expireTimeAfter;
        /** 过期时间不晚于该时刻（用于捞过期单；NULL 不参与比较） */
        @CriteriaField(field = "expireTime", operator = Operator.LE)
        LocalDateTime expireTimeBefore;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<PayOrder, Long>> orderByAsc;
        /** 是否回填渠道配置（list / page 生效，按 channelCode 批量查后写入 PayOrderDTO.channel） */
        @CriteriaField(ignore = true)
        Boolean needChannel;

        public QueryWrapper<PayOrder> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, PayOrder.class);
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
    class PayOrderDTO extends PayOrder {
        /** 渠道配置：needChannel=true 时由 assemble 批量回填 */
        private PayChannelService.PayChannelDTO channel;

        public Set<PayOrder.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(PayOrder.Feature.values(), getFeature());
        }
    }
}
