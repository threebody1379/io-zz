/**
 * 电商-订单履约路径（fulfill）包。
 * <p>
 * 订单行的 {@code deliveryType} 决定「怎么把货交出去」，本包把它收敛成
 * {@link io.zz.ecs.order.fulfill.FulfillProcessor.FulfillPath} 两条路径，每条路径一个
 * {@link io.zz.ecs.order.fulfill.FulfillProcessor} 实现：
 * <ul>
 *     <li>快递：建 {@code tms_express_order}，回填快递单号，行状态由物流签收消息回写；</li>
 *     <li>线下服务次数权益：虚拟权益、门店自提 / 到店核销统一按次数发放权益实例，
 *         发放完成即在发起侧把行状态推进到 {@code COMPLETED}。</li>
 * </ul>
 * 一次履约是「订单 + 业务单号 {@code bizNo}（取订单号）+ 同一路径下若干明细」的批次：
 * 执行器按「路径 + 交付编码」分批，例如两个商品共用一个包裹时只建一张快递单、两行回填同一单号。
 * <p>
 * 编排入口是 {@link io.zz.ecs.order.fulfill.FulfillExecutor}：订单变更事件 handler 直接调它的
 * {@code execute(orderId)}，由它回查订单与待履约行、分批调
 * {@link io.zz.ecs.order.fulfill.FulfillProcessorRegistry} 分发，逐行回填 {@code order_item.fulfill_no}，
 * 并按处理器声明的目标状态在同一事务内 CAS 推进行状态、聚合刷新订单主状态。
 * 处理器只负责「建外部单据 + 逐行返回单号与目标状态」，不写订单明细、不刷主状态、不开事务。
 * <p>
 * 到店核销发生在权益域（次数扣减 + {@code member_log} 留痕），属于交付物自身生命周期，
 * 不回写订单；因此权益路径的行完成以「发放完成」为准，不依赖核销动作或 MQ 消息。
 * 快递路径的回调仍按路径下沉：事件 handler 过滤消息并构造带路径的 {@code FulfillCallbackContext}，
 * 由 {@link io.zz.ecs.order.fulfill.FulfillCallbackExecutor} 统一 CAS 推进与聚合刷新。
 */
package io.zz.ecs.order.fulfill;
