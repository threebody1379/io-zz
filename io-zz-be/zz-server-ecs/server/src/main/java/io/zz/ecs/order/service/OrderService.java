package io.zz.ecs.order.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.merchant.service.MerchantService.MerchantDTO;
import io.zz.ecs.merchant.service.MerchantStoreService.MerchantStoreDTO;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderDiscount;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.support.common.enums.Currency;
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

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 订单中心：订单主表 + 明细 / 优惠 / 收款记录的查询与维护。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface OrderService {

    IPage<OrderDTO> page(PageReq pageReq);

    List<OrderDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 订单动作统一入口：校验请求 -> 加载订单（{@link OrderProcessor.Action#isLoadOrder()} 为 false 的动作除外）
     * -> 按 {@link ProcessReq#getAction()} 分发到对应的 {@link OrderProcessor}。
     * <p>
     * 动作参数放在 {@link ProcessReq#getParams()}，由各处理器通过
     * {@link OrderProcessor.ProcessContext#params(Class)} 解析自己需要的字段；
     * 返回值统一为 {@link OrderProcessor.ProcessResult}（订单 + 各动作额外数据）。
     */
    OrderProcessor.ProcessResult process(ProcessReq processReq);

    /**
     * 行履约：把指定明细批量推进到目标履约状态，再由「所有行」聚合回写订单主表履约态。
     * <p>
     * 行状态只在这里写（{@code upsert} 会忽略明细传入的 fulfillStatus），避免多处写入导致
     * 行状态与订单状态分叉；每次推进都按 {@link OrderItem.FulfillStatus#getPrev()} 做 CAS。
     */
    OrderDTO fulfill(FulfillReq fulfillReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FulfillReq {
        Long orderId;
        /** 本次履约的明细ID（必须都属于该订单） */
        Set<Long> itemIds;
        /** 目标状态：只允许 FULFILLING / COMPLETED */
        OrderItem.FulfillStatus target;
        String remark;
        WebOperator operator;
    }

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
        // 订单号精确 / 模糊
        String orderNo;
        @CriteriaField(field = "order_no", operator = Operator.LIKE)
        String orderNoLike;
        /** 按明细商品类型筛选：命中「至少含一行该类型商品」的订单（非订单表字段，走 IN 子查询） */
        @CriteriaField(ignore = true)
        Sku.ProductType itemType;
        Order.Platform sourcePlatform;
        Long merchantId;
        Long storeId;
        Long memberId;
        Order.TradeScene tradeScene;
        Order.Status status;
        @CriteriaField(field = "status", operator = Operator.IN)
        Set<Order.Status> statuses;
        Order.PayStatus payStatus;
        Currency currency;
        Long orgId;
        // 下单时间区间（闭区间，前端传 ISO 时间串）
        @CriteriaField(field = "order_time", operator = Operator.GE)
        LocalDateTime orderTimeFrom;
        @CriteriaField(field = "order_time", operator = Operator.LE)
        LocalDateTime orderTimeTo;
        /** 过期时间不晚于该时刻（用于捞待支付超时单；NULL 不参与比较） */
        @CriteriaField(field = "expire_time", operator = Operator.LE)
        LocalDateTime expireTimeBefore;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Boolean needItems;
        @CriteriaField(ignore = true)
        Boolean needDiscounts;
        @CriteriaField(ignore = true)
        Boolean needPayments;
        /** 是否回查完整商户 / 门店档案（表里只存 merchant_id / store_id，不冗余） */
        @CriteriaField(ignore = true)
        Boolean needMerchant;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Order, Long>> orderByAsc;

        public QueryWrapper<Order> toQueryWrapper() {
            QueryWrapper<Order> wrapper = QueryWrapperHelper.fromBean(this, Order.class);
            if (itemType != null) {
                wrapper.apply("id IN (SELECT oi.order_id FROM order_item oi WHERE oi.item_type = {0})",
                        itemType.name());
            }
            return wrapper;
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

    /**
     * 订单写入：主表字段走 {@code order}，明细 / 优惠按 id 是否为空区分新增与更新。
     * <p>
     * 收款记录（{@link OrderPayment}）不在这里写：只由支付中心回写，管理端只读。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Order order;
        /** 订单明细：null 表示不修改；新增订单时必填 */
        List<OrderItem> items;
        /** 订单优惠：null 表示不修改；空列表表示清空优惠 */
        List<OrderDiscount> discounts;

        Set<Order.Feature> enableFeatures;
        Set<Order.Feature> disableFeatures;

        /**
         * 支付 / 退款事件回写专用：允许更新 {@code paidAmount} / {@code refundAmount}，
         * 普通（管理端 / 动作侧）upsert 一律用库中旧值覆盖这两个字段。
         * 只由 {@code OrderPayServiceImpl#handlePaid} 与 {@code OrderRefundHandler#onRefundSucceeded} 设置。
         */
        boolean paymentWriteback;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        OrderDTO order;
    }

    /**
     * 订单动作请求：所有动作共用一套入参。
     * <p>
     * 只有定位订单与分发动作需要的字段放在这里，各动作自己的业务参数统一放 {@link #params}，
     * 由处理器自行解析（新增动作不需要改请求模型）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 动作（必填） */
        OrderProcessor.Action action;
        /** 订单ID（与 orderNo 二选一；下单无需传） */
        Long id;
        /** 订单号（与 id 二选一；下单无需传） */
        String orderNo;
        /** 动作参数：请求体原样传入，处理器按需解析 */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    // 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OrderDTO extends Order {
        /** 订单明细（order_item） */
        private List<OrderItem> items;
        /** 优惠明细（order_discount） */
        private List<OrderDiscount> discounts;
        /** 收款记录（order_payment，支付中心回写） */
        private List<OrderPayment> payments;
        /** 商户档案（needMerchant=true 时按 merchantId 回查，非落库字段） */
        private MerchantDTO merchant;
        /** 门店档案（needMerchant=true 时按 storeId 回查，非落库字段） */
        private MerchantStoreDTO store;

        public Set<Order.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Order.Feature.values(), getFeature());
        }
    }
}
