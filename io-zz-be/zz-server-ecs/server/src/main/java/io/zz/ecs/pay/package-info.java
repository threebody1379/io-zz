/**
 * 电商-支付中心：支付渠道配置 / 支付订单 / 支付退款单 / 支付通知日志。
 * <p>
 * 支付单的门店口径：{@code pay_order.store_id} 关联主数据 {@code md_store.id}；
 * 支付单不冗余门店编码与名称快照，线下渠道报文（微信 store_info.id / 支付宝 store_id 及门店名称）
 * 一律按 {@code store_id} 回查主数据门店档案；线下支付必须能定位到启用中的门店。
 */
package io.zz.ecs.pay;
