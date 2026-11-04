/**
 * 电商-商户中心（merchant）模块。
 * <p>
 * 商户与门店分层：{@code merchant} 是结算 / 资质 / 组织归属主体，一个商户下可挂多个
 * {@code merchant_store}（门店）。商户编码是 {@code merchant.code}，门店编码是 {@code merchant_store.code}。
 * <p>
 * 线下支付渠道报文里的门店号统一取 {@code merchant_store.code}，门店编码创建后不可变；
 * 支付单 / 订单只存商户ID与门店ID，不冗余编码与名称，展示与渠道报文均按 ID 回查档案。
 * <p>
 * 订单侧通过 {@code order.merchant_id} + {@code order.store_id} 关联本模块（不冗余名称），
 * 展示时按 ID 回查，避免改名后订单里留下失真快照。
 */
package io.zz.ecs.merchant;
