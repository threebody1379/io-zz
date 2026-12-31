package io.zz.ecs.tms.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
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
 * 物流单的查询与维护。单号由后端生成且创建后不可变；只存供应商ID，展示时批量回查档案。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface ExpressOrderService {

    IPage<ExpressOrderDTO> page(PageReq pageReq);

    List<ExpressOrderDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 向承运商查询运单当前状态（只读，不回写 tms_express_order.status）。
     * 状态回填由 {@code ExpressOrderStatusSyncJob} 定时查询 provider 后调 upsert 完成。
     */
    StatusDTO queryStatus(StatusReq req);

    /**
     * 发货下单取号：调承运商 provider 生成运单号，经 upsert 回写 tracking_no / status / ship_time。
     * 新建待发货单时由 {@code ExpressOrderHandler} 自动触发，HTTP /dispatch 仅用于失败补偿；
     * MOCK 承运商下不发真实请求，用于本地模拟发货。
     */
    UpsertDTO dispatch(DispatchReq req);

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

        String expressOrderNo;
        String trackingNo;
        Long supplierId;
        Long orderId;
        String orderNo;
        ExpressOrder.Status status;
        @CriteriaField(field = "status", operator = Operator.IN)
        Set<ExpressOrder.Status> statuses;
        // 发货时间区间（闭区间，前端传 ISO 时间串）
        @CriteriaField(field = "ship_time", operator = Operator.GE)
        LocalDateTime shipTimeFrom;
        @CriteriaField(field = "ship_time", operator = Operator.LE)
        LocalDateTime shipTimeTo;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /** 是否回查物流供应商档案（表里只存 supplier_id，不冗余档案字段） */
        @CriteriaField(ignore = true)
        Boolean needSupplier;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<ExpressOrder, Long>> orderByAsc;

        public QueryWrapper<ExpressOrder> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, ExpressOrder.class);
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
        ExpressOrder expressOrder;
        /**
         * 需要显式置空的字段（Java 属性名）。updateById 默认忽略 null 字段，
         * 前端把字段更新为空时通过该属性声明。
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
        ExpressOrderDTO expressOrder;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StatusReq {
        /** 物流单ID（tms_express_order.id） */
        Long expressOrderId;
        /** 承运商运单号；不传取物流单上的 tracking_no */
        String trackingNo;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StatusDTO {
        Long expressOrderId;
        String expressOrderNo;
        String trackingNo;
        Long supplierId;
        LogisticsSupplier.Type supplierType;
        /** 本地库中维护的状态 */
        ExpressOrder.Status localStatus;
        /** 承运商返回的当前状态 */
        ExpressOrder.Status channelStatus;
        /** 承运商原始状态编码 */
        String rawStatus;
        String description;
        LocalDateTime time;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DispatchReq {
        /** 物流单ID（tms_express_order.id） */
        Long expressOrderId;
        /** 由 Controller 注入，不接收前端传入 */
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ExpressOrderDTO extends ExpressOrder {
        /** 物流供应商档案（needSupplier=true 时按 ID 批量回查） */
        private LogisticsSupplier supplier;
    }
}
