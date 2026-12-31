/**
 * 售后动作层：根包只放公共契约 {@code OrderAfterSaleProcessor}（Action / ProcessContext / ProcessResult）。
 * <ul>
 *     <li>{@code common}：跨类型通用的动作处理器、统一写入口与类型流程注册表；</li>
 *     <li>{@code cancel} / {@code refund} / {@code returnrefund} / {@code exchange}：
 *         四类售后各自的流程实现（{@code AfterSaleTypeFlow}），换货专属的发货动作也放在 {@code exchange}。</li>
 * </ul>
 * 通用动作通过注册表按 {@code Type} 找到流程实现，不在通用处理器里写类型分支。
 */
package io.zz.ecs.order.processor.aftersale;
