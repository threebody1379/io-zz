/**
 * 仅退款售后流程包。
 * <p>
 * {@code RefundOnlyAfterSaleFlow} 实现 {@code common.AfterSaleTypeFlow}，承载
 * {@code OrderAfterSale.Type#REFUND} 的差异化规则：发起退款前按订单最新资金事实复核可退额度。
 * 通用动作（审核 / 退款）仍在 {@code common} 包。
 */
package io.zz.ecs.order.processor.aftersale.refund;
