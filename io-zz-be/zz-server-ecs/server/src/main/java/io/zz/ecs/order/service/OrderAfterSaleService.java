package io.zz.ecs.order.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.support.common.web.WebOperator;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 售后中心：售后单 + 明细的查询与维护。
 * <p>
 * 覆盖取消订单 / 仅退款 / 退货退款 / 换货四类逆向交易；状态流转（审核 / 寄回 / 退款 / 换货发货）
 * 由动作处理器按 {@code OrderAfterSale.Status} 的 CAS 约束推进，本服务只负责 CRUD、约束校验与退款回写。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface OrderAfterSaleService {

    IPage<AfterSaleDTO> page(PageReq pageReq);

    List<AfterSaleDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 售后动作统一入口：按 {@link OrderAfterSaleProcessor.Action} 分发到对应处理器。
     * <p>
     * 动作参数放在 {@link ProcessReq#getParams()}，由各处理器通过
     * {@link OrderAfterSaleProcessor.ProcessContext#params(Class)} 解析，新增动作不需要改请求模型。
     */
    OrderAfterSaleProcessor.ProcessResult process(ProcessReq processReq);

    /**
     * 退款成功回写：{@code actualRefundAmount} 是支付侧「该售后单累计成功退款」的权威值（只增不减）。
     * <p>
     * 分次退款（定金 + 尾款）未收齐时只回写累计实退金额、保持 REFUNDING；收齐申请退款金额后
     * 才推进到 COMPLETED 并落完成时间。幂等：终态直接跳过，重复事件携带相同金额 / 退款单号时不做变更。
     */
    void completeRefund(Long afterSaleId, BigDecimal actualRefundAmount, String refundNo, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String afterSaleNo;
        @CriteriaField(field = "after_sale_no", operator = Operator.LIKE)
        String afterSaleNoLike;
        Long orderId;
        String orderNo;
        Long memberId;
        Long merchantId;
        Long storeId;
        OrderAfterSale.Type type;
        @CriteriaField(field = "type", operator = Operator.IN)
        Set<OrderAfterSale.Type> types;
        OrderAfterSale.Status status;
        @CriteriaField(field = "status", operator = Operator.IN)
        Set<OrderAfterSale.Status> statuses;
        OrderAfterSale.ReasonType reasonType;
        /** 申请时间区间（闭区间，前端传 ISO 时间串） */
        @CriteriaField(field = "apply_time", operator = Operator.GE)
        LocalDateTime applyTimeFrom;
        @CriteriaField(field = "apply_time", operator = Operator.LE)
        LocalDateTime applyTimeTo;

        @CriteriaField(ignore = true)
        Boolean needItems;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<OrderAfterSale, Long>> orderByAsc;

        public QueryWrapper<OrderAfterSale> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, OrderAfterSale.class);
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

    /**
     * 售后写入：主表字段走 {@code order_after_sale}，明细按 id 是否为空区分新增与更新。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        OrderAfterSale afterSale;
        /** 售后明细：null 表示不修改；新增售后单时必填 */
        List<OrderAfterSaleItem> items;

        Set<OrderAfterSale.Feature> enableFeatures;
        Set<OrderAfterSale.Feature> disableFeatures;

        /** 动作日志类型：不传时按新建 / 变更记为 CREATE / UPDATE，由动作处理器显式指定语义动作 */
        OrderLog.Action logAction;
        /** 动作日志摘要：不传时按状态变化自动生成 */
        String logContent;

        String scene;
        WebOperator operator;
    }

    /**
     * 售后动作请求：所有动作共用一套入参。
     * <p>
     * 只有定位售后单与分发动作需要的字段放在这里，各动作自己的业务参数统一放 {@link #params}，
     * 由处理器自行解析（新增动作不需要改请求模型）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 动作（必填） */
        OrderAfterSaleProcessor.Action action;
        /** 售后单ID（与 afterSaleNo 二选一；建单无需传） */
        Long id;
        /** 售后单号（与 id 二选一；建单无需传） */
        String afterSaleNo;
        /** 动作参数：请求体原样传入，处理器按需解析 */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AfterSaleDTO afterSale;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AfterSaleDTO extends OrderAfterSale {
        /** 售后明细（order_after_sale_item） */
        private List<OrderAfterSaleItem> items;

        public Set<OrderAfterSale.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(OrderAfterSale.Feature.values(), getFeature());
        }
    }
}
