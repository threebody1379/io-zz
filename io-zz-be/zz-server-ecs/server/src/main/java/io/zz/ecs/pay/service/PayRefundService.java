package io.zz.ecs.pay.service;

import io.zz.ecs.pay.entity.PayRefund;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

/**
 * 支付退款单写操作：建单落库与渠道退款通知。
 * <p>
 * 退款单据不对外提供动作接口：发起退款（建单）与执行退款（渠道出款、可重试）统一由支付单驱动
 * （{@code PayOrderProcessor.Action.REFUND} / {@code REFUND_EXECUTE}），其中执行动作由退款单新建事件
 * 自动触发（{@code PayRefundExecuteHandler}）；渠道异步退款通知走 {@link #callback} 独立入口。
 * <p>
 * 查询能力在 {@link PayRefundQueryService}，只读页面可直接注入查询接口。
 */
public interface PayRefundService {

    /**
     * 退款单建单 / 状态落库（INIT），金额不得超过支付单剩余可退金额。
     * <p>
     * <b>仅供内部动作调用</b>：退款单由支付单发起（{@code PayOrderProcessor.Action.REFUND}），
     * 外部不提供创建 / 更新入口；执行退款与退款通知也都通过这里回写退款状态并广播 UPSERTED 事件。
     */
    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 处理渠道异步退款通知（验签 + 幂等 + 状态流转 + 落通知日志）。
     * <p>
     * 回调由渠道触发、不由调用者选择，因此单独作为入口，不走支付单的 Action 分发。
     */
    PayRefundQueryService.PayRefundDTO callback(CallbackReq callbackReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        PayRefund refund;

        Set<PayRefund.Feature> enableFeatures;
        Set<PayRefund.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        PayRefundQueryService.PayRefundDTO refund;
    }

    /**
     * 渠道异步退款通知（已由 Controller 归一化为支付中心内部结构）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CallbackReq {
        /**
         * 退款单号
         */
        String refundNo;
        /**
         * 通知来源渠道编码（与退款单渠道不一致时拒绝）
         */
        String channelCode;
        /**
         * 渠道通知的退款结果
         */
        Boolean success;
        /**
         * 渠道通知退款金额
         */
        BigDecimal refundAmount;
        /**
         * 渠道退款单号
         */
        String channelRefundNo;
        /**
         * 渠道通知ID（渠道侧唯一，用于幂等）
         */
        String channelCallbackNo;
        /**
         * 签名
         */
        String sign;
        Map<String, String> headers;
        String body;
        String httpMethod;
        String sourceIp;
        LocalDateTime callbackTime;
    }
}
