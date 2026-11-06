/**
 * 电商-订单履约路径（fulfill）包。
 * <p>
 * 订单行的 {@code deliveryType} 决定「怎么把货交出去」，本包把它收敛成
 * {@link io.zz.ecs.order.fulfill.FulfillProcessor.FulfillPath} 三条路径，每条路径一个
 * {@link io.zz.ecs.order.fulfill.FulfillProcessor} 实现：
 * <ul>
 *     <li>快递：建 {@code tms_express_order}，回填快递单号；</li>
 *     <li>权益：按 {@code member_benefit_rule} 发放 N 份权益，回填权益编码；</li>
 *     <li>空履约：自提 / 到店核销，不产生外部单据，也不推进行状态。</li>
 * </ul>
 * 一次履约是「订单 + 业务单号 {@code bizNo}（取订单号）+ 同一路径下若干明细」的批次：
 * 执行器按「路径 + 交付编码」分批，例如两个商品共用一个包裹时只建一张快递单、两行回填同一单号。
 * <p>
 * 编排入口是 {@link io.zz.ecs.order.fulfill.FulfillExecutor}：订单变更事件 handler 直接调它的
 * {@code execute(orderId)}，由它回查订单与待履约行、分批调
 * {@link io.zz.ecs.order.fulfill.FulfillProcessorRegistry} 分发，并逐行回填 {@code order_item.fulfill_no}。
 * 处理器只负责「建外部单据 + 逐行返回单号」，不写订单明细、不刷新订单主状态、不开事务
 * （整体运行在 {@code FulfillExecutor#execute} 的事务内）。
 * <p>
 * 履约状态回调同样按路径下沉：事件 handler 过滤消息并构造带路径的 {@code FulfillCallbackContext}，
 * 各 {@link io.zz.ecs.order.fulfill.FulfillProcessor} 实现用 {@code callback} 处理自己的
 * 事件解析、状态映射与定位明细；{@link io.zz.ecs.order.fulfill.FulfillCallbackExecutor}
 * 只做分发与统一 CAS 推进，行状态更新成功才刷新订单主状态。
 * 发起与回传两个执行器共同构成履约闭环。
 */
package io.zz.ecs.order.fulfill;
