/**
 * 电商-运输管理（tms）模块：维护物流供应商档案与物流单。
 * <p>
 * 物流供应商（{@code tms_supplier}）是承运商主档，以 {@code id} 为标识、{@code type} 为路由键；
 * {@code type} 成对声明 {@code configClass}（接入参数类，反序列化 ext 并校验）
 * 与 {@code providerClass}（适配器实现类，按 class 从 Spring 容器取 Bean），
 * 参数与实现的绑定参考 MemberBenefitRule / PayChannel 的 {@code Type#getConfigClass()} 范式。
 * SF 对接丰桥网关；MOCK 是仅本地联调装配的模拟承运商，内存模拟发货取号与状态推进，
 * 由 {@code tms.mock-provider.enabled=true} 开启（缺省关闭）。
 * <p>
 * 物流单（{@code tms_express_order}）是发货单据，单号由后端生成，只存 {@code supplier_id} 关联供应商，
 * 不冗余档案字段，展示时按 ID 批量回查 type / description。档案变更不发事件，仅物流单变更广播。
 * 新建待发货单时由 {@code ExpressOrderHandler} 消费 {@code TMS_EXPRESS_ORDER_UPSERTED} 自动调 dispatch
 * 下单取号（不区分 SF / MOCK，建单来源不限），回写仍走 upsert；回写产生的二次事件因单上已有运单号而终止，
 * HTTP /dispatch 仅作失败补偿。
 * {@code /tms/express-order/status} 向承运商查询实时状态，只读；{@code ExpressOrderStatusSyncJob} 定时
 * 查未完结快递单、直接调 provider 查询、按状态机校验后经 upsert 回填，保证审计与变更事件。
 * <p>
 * 订单侧只通过 {@code order_id} / {@code order_no} 与物流单关联，本模块不反向改写订单；
 * 后续如需包裹明细，可在 {@code tms_express_order} 下按主子表范式扩展。
 */
package io.zz.ecs.tms;
