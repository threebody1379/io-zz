/**
 * 电商-订单中心（order）模块。
 * <p>
 * 承载自有商城订单：订单统一落 {@code order}（订单主表），按行拆分 {@code order_item}（订单明细）、
 * {@code order_discount}（订单优惠明细）；每次成功收款落 {@code order_payment}（订单支付）。
 * 外部平台（天猫 / 京东 / 携程 / 美团等）暂不接入，后续对接时再扩展。
 * <p>
 * 拆分原则：主表只放订单级汇总与状态，金额明细下沉子表；子表全部通过 {@code order_id} 归集。
 * <p>
 * 商户与门店：{@code order.merchant_id} 是归属 / 结算主体，{@code order.store_id} 是履约门店；
 * {@code order_payment} 只快照这两个 ID（对齐支付单），不存编码与名称；
 * 线下支付渠道门店号由支付侧按门店ID回查 {@code merchant_store.code}，展示时按 ID 批量回查档案。
 */
package io.zz.ecs.order;
