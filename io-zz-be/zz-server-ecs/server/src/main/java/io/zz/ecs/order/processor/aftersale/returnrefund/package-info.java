/**
 * 退货退款售后处理包。
 * <p>
 * 承载 {@code OrderAfterSale.Type#RETURN_REFUND} 的售后动作（审核 / 待寄回 / 已寄回 / 退款中 / 完成等），
 * 处理器实现 {@code io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor}。
 * <p>
 * 包名使用 {@code returnrefund} 而非 {@code return}：{@code return} 是 Java 关键字，不能作为包名；
 * 同时与售后类型 {@code RETURN_REFUND} 对齐。
 */
package io.zz.ecs.order.processor.aftersale.returnrefund;
