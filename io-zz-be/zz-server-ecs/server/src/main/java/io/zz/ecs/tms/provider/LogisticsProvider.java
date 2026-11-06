package io.zz.ecs.tms.provider;

import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.support.common.exception.ResultCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 物流供应商（承运商）适配器：实现类由 {@link LogisticsSupplier.Type#getProviderClass()} 指定，
 * 调用方通过 {@link LogisticsProviderRegistry} 按 class 从 Spring 容器取 Bean。
 * <p>
 * 请求/返回模型定义在接口内部（与 Service 的 Req/DTO 约定一致），入参复用实体，不新建 DTO 包。
 * 适配器只负责与承运商系统交互，不落库、不改物流单状态；状态回写由调用方经 upsert 完成。
 */
public interface LogisticsProvider {

    /**
     * 下单取号：向承运商预约运单，返回承运商运单号（{@code tms_express_order.tracking_no}）。
     */
    CreateResult createExpressOrder(CreateReq req);

    /**
     * 查询运单轨迹。
     */
    TrackResult queryTrack(TrackReq req);

    /**
     * 查询运单当前状态：适配器把承运商路由/状态节点映射为 {@link ExpressOrder.Status}。
     * <p>
     * 只读查询，不回写 {@code tms_express_order.status}；本地状态与渠道状态由调用方对比。
     */
    StatusResult queryStatus(StatusReq req);

    /**
     * 取消运单：渠道不支持时缺省拒绝，实现类可覆盖为空实现。
     */
    default void cancelExpressOrder(CancelReq req) {
        throw ResultCode.INVALID_PARAMS.toException("该物流供应商不支持取消运单");
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CreateReq {
        /** 供应商档案（凭据从 ext 读取，不单独建配置表） */
        private LogisticsSupplier supplier;
        /** 物流单（收发货信息、件数、重量） */
        private ExpressOrder expressOrder;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CreateResult {
        /** 承运商运单号 */
        private String trackingNo;
        /** 承运商业务响应，供排障留痕 */
        private String rawResponse;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TrackReq {
        private LogisticsSupplier supplier;
        private String trackingNo;
        /** 客户订单号：无运单号时按订单号查路由 */
        private String orderId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TrackResult {
        private String trackingNo;
        private List<TrackItem> items;
        /** 由最后一个路由节点推断的当前状态 */
        private ExpressOrder.Status status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TrackItem {
        private LocalDateTime time;
        /** 承运商原始状态编码 / 描述 */
        private String status;
        private String description;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StatusReq {
        private LogisticsSupplier supplier;
        private String trackingNo;
        /** 客户订单号：无运单号时按订单号查询 */
        private String orderId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StatusResult {
        private String trackingNo;
        /** 映射后的本系统物流状态 */
        private ExpressOrder.Status status;
        /** 承运商原始状态编码，便于对不上时排障 */
        private String rawStatus;
        private String description;
        private LocalDateTime time;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CancelReq {
        private LogisticsSupplier supplier;
        private String trackingNo;
        /** 下单时使用的客户订单号（tms_express_order.express_order_no） */
        private String orderId;
    }
}
