package io.zz.ecs.order.service;

/**
 * 订单收款回写。
 * <p>
 * 主动发起支付属于外部动作，统一走 {@code POST /order/process}（{@code action=PAY}，见
 * {@code io.zz.ecs.order.processor.order.impl.OrderPrepayProcessor}）并按渠道收款；
 * 现金也是一条支付渠道（{@code pay_channel.type=CASH}），订单侧不区分渠道差异。
 * 本接口只承载「支付成功后回写订单」这一被动收敛逻辑，由支付中心 {@code PAY_ORDER_PAID} 事件驱动。
 * <p>
 * 订单主表的 {@code paid_amount} / {@code pay_status} 一律按 {@code order_payment} 汇总，
 * 收款明细只记成功收款，过程态留在支付中心。
 */
public interface OrderPayService {

    /** 支付单业务类型：订单支付（pay_order.biz_type，biz_no 存 order.order_no） */
    String BIZ_TYPE_ORDER = "ORDER";

    /**
     * 支付成功回写订单（幂等）。
     * <p>
     * {@code order_payment.pay_no} 唯一，重复投递不会重复记账；只处理 {@code bizType=ORDER}
     * 且支付单状态为 SUCCESS 的单据。
     */
    void handlePaid(String payNo);
}
