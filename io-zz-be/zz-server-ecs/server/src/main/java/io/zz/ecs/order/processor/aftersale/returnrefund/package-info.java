/**
 * 退货退款售后流程包。
 * <p>
 * 包名使用 {@code returnrefund} 而非 {@code return}：{@code return} 是 Java 关键字，不能作为包名；
 * 同时与售后类型 {@code RETURN_REFUND} 对齐。
 * <p>
 * {@code ReturnRefundAfterSaleFlow} 实现 {@code common.AfterSaleTypeFlow}，承载该类型的差异化规则：
 * 必须确认收到退货（有寄回时间）且订单仍有可退额度才能发起退款。
 * 寄回 / 收货等通用动作在 {@code common} 包；退货入库与库存联动待库存模块落地后接入。
 */
package io.zz.ecs.order.processor.aftersale.returnrefund;
