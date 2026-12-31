package io.zz.ecs.order.service;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 订单 / 售后单操作日志（{@code order_log}，append-only）：全生命周期留痕的唯一写入口。
 * <p>
 * 下单 / 支付回写 / 取消 / 关闭 / 发货 / 完成 / 退款 / 核销等订单动作一律调用本服务；
 * 售后单动作传 {@code refType=AFTER_SALE}、{@code refId=售后单ID}，{@code orderId} 仍填
 * 关联订单ID 便于串联，不在各处理器里直接操作 Mapper，保证操作人、时间与摘要口径一致。
 */
public interface OrderLogService {

    void record(RecordReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RecordReq {
        /** 归属单据类型（必填：订单 ORDER / 售后单 AFTER_SALE） */
        OrderLog.RefType refType;
        /** 归属单据ID（必填：order.id / order_after_sale.id） */
        Long refId;
        /** 关联订单ID（必填，售后单日志填其所属订单ID） */
        Long orderId;
        /** 关联订单号（冗余，便于按单号追溯） */
        String orderNo;
        /** 操作类型（必填，非状态类操作 fromStatus/toStatus 留空） */
        OrderLog.Action action;
        /** 变更前订单状态（售后单日志留空，状态变化写 content） */
        Order.Status fromStatus;
        /** 变更后订单状态（售后单日志留空，状态变化写 content） */
        Order.Status toStatus;
        /** 日志摘要（为空时取操作类型描述） */
        String content;
        /** 日志时间（为空取当前时间） */
        LocalDateTime logTime;
        /** 操作人（为空按系统处理） */
        WebOperator operator;
    }
}
