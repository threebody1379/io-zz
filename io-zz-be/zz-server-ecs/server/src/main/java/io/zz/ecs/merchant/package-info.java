/**
 * 电商-商户中心（merchant）模块。
 * <p>
 * 维护商户 / 门店档案：一商户对应一门店，{@code merchant.code} 即门店编码，
 * 线下支付渠道报文里的门店号（{@code pay_order.store_no}）统一取该编码。
 * <p>
 * 订单侧通过 {@code order.merchant_id} 关联本模块（不冗余编码 / 名称），
 * 展示门店编码 / 名称时按 ID 回查，避免商户改名后订单里留下失真快照。
 */
package io.zz.ecs.merchant;
