/**
 * 售后通用动作包：跨四类售后（取消 / 仅退款 / 退货退款 / 换货）复用的处理器与基础设施。
 * <ul>
 *     <li>{@code Apply / Approve / Reject / WaitReturn / Return / Returned / Refund / Close}：通用动作处理器，
 *         每个 {@code OrderAfterSaleProcessor.Action} 一个 {@code @Component}；</li>
 *     <li>{@code AfterSaleWriter}：状态推进、字段回写、日志与事件的统一入口；</li>
 *     <li>{@code AfterSaleTypeFlow} / {@code AfterSaleTypeFlows}：类型流程钩子与注册表，
 *         通用处理器只依赖它们，具体规则下沉到各流程包。</li>
 * </ul>
 */
package io.zz.ecs.order.processor.aftersale.common;
