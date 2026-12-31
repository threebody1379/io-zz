/**
 * 换货售后流程包。
 * <p>
 * {@code ExchangeAfterSaleFlow} 实现 {@code common.AfterSaleTypeFlow}，承载
 * {@code OrderAfterSale.Type#EXCHANGE} 的差异化规则：审核通过生成 0 元免支付换货单并回写
 * {@code exchangeOrderNo}，发货时确认换货单已支付以触发履约发出新货。
 * <p>
 * {@code ExchangeSendAfterSaleProcessor} 是换货专属动作（RETURNED → EXCHANGING → COMPLETED），
 * 因此也放在本包；申请 / 审核 / 寄回 / 收货等通用动作在 {@code common} 包。
 */
package io.zz.ecs.order.processor.aftersale.exchange;
