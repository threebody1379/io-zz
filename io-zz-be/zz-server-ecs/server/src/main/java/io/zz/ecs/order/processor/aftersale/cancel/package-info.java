/**
 * 取消订单售后流程包。
 * <p>
 * {@code CancelAfterSaleFlow} 实现 {@code common.AfterSaleTypeFlow}，承载
 * {@code OrderAfterSale.Type#CANCEL} 的差异化规则：未付款审核通过即完成（无退款）、
 * 已付款的退款准入与防重复出款校验。通用动作（审核 / 退款）仍在 {@code common} 包。
 */
package io.zz.ecs.order.processor.aftersale.cancel;
