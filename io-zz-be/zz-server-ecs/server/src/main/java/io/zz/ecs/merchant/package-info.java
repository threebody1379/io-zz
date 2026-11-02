/**
 * 电商-商户中心（merchant）模块。
 * <p>
 * 维护商户 / 门店档案：一商户对应一门店，{@code merchant.code} 即门店编码，
 * 线下支付渠道报文里的门店号（{@code pay_order.store_no}）统一取该编码。
 * <p>
 * 订单侧通过 {@code order.merchant_id} 关联本模块，并冗余 {@code merchant_code} / {@code merchant_name}
 * 便于列表展示、检索与对账，避免每次查询回表。
 */
package io.zz.ecs.merchant;
