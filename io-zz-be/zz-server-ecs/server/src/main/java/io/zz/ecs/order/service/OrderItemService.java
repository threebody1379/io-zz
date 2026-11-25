package io.zz.ecs.order.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 订单明细的查询与维护：只维护 {@code order_item} 单表。
 * <p>
 * 明细由订单聚合在建单时创建，本服务只做「已有行」的条件更新（履约单号回填、行履约状态推进），
 * 不负责金额 / 建单快照，也不发事件：订单变更事件统一由 {@link OrderService#upsert} 广播，
 * 行变更后的订单主状态由调用方走 {@link OrderService#refreshFulfillStatus} 聚合刷新。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface OrderItemService {

    IPage<OrderItemDTO> page(PageReq req);

    List<OrderItemDTO> list(ListReq req);

    /**
     * 条件更新：{@code item.id} 必填，按 {@code expectFulfillStatuses} / {@code expectNullFields}
     * 做 DB 级 CAS，命中才写入；{@code UpsertDTO.changed} 表示本次是否实际更新。
     */
    UpsertDTO upsert(UpsertReq req);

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

        Long orderId;
        @CriteriaField(field = "order_id", operator = Operator.IN)
        Set<Long> orderIds;
        String orderNo;
        /** 订单明细业务单号（履约消息反查本行用） */
        String orderItemNo;
        Long skuId;
        String skuCode;
        SpuSku.ProductType itemType;
        SpuSku.DeliveryType deliveryType;
        OrderItem.FulfillStatus fulfillStatus;
        @CriteriaField(field = "fulfill_status", operator = Operator.IN)
        Set<OrderItem.FulfillStatus> fulfillStatuses;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /** 只要「履约单号尚未回填」的行（JSON 列为 SQL NULL），供履约链路重新捞取待发起的行 */
        @CriteriaField(ignore = true)
        Boolean fulfillNoUnbound;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<OrderItem, Long>> orderByAsc;

        public QueryWrapper<OrderItem> toQueryWrapper() {
            QueryWrapper<OrderItem> wrapper = QueryWrapperHelper.fromBean(this, OrderItem.class);
            if (Boolean.TRUE.equals(fulfillNoUnbound)) {
                wrapper.isNull("fulfill_no");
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

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /** 待写入明细：id 必填；非 null 字段才进 SET */
        OrderItem item;
        /** CAS：库中 fulfill_status 必须属于该集合（空表示不校验） */
        Set<OrderItem.FulfillStatus> expectFulfillStatuses;
        /** CAS：这些 Java 属性名对应列在库中必须为 NULL（如 fulfillNo，保证单号只回填一次） */
        List<String> expectNullFields;
        /** 需要显式置空的字段（Java 属性名）：update 默认忽略 null 字段 */
        List<String> updateNullFields;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        /** CAS 是否命中并实际更新；false 表示并发已被其它消费者处理，调用方应跳过后续编排 */
        boolean changed;
        OrderItemDTO item;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OrderItemDTO extends OrderItem {
    }
}
