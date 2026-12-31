/**
 * 支付单动作处理器实现：一个动作一个 {@code @Component}，由 {@code PayOrderService#process}
 * 按 {@link io.zz.ecs.pay.processor.PayOrderProcessor.Action} 分发。
 * <p>
 * 分包规则：
 * <ul>
 *     <li>{@code pay}：全部动作处理器，实现 {@link io.zz.ecs.pay.processor.PayOrderProcessor}
 *         （下单 / 付款码 / 查单 / 撤销 / 关单 / 发起退款 / 执行退款）—— 只放外部服务发起的动作；
 *         退款单由支付单派生：{@code RefundApplyProcessor} 只建单，{@code RefundExecuteProcessor} 调渠道出款，
 *         不在退款单上另开动作；</li>
 *     <li>非外部动作不进入 Action 分发：渠道异步通知走 {@code PayOrderService#callback} /
 *         {@code PayRefundService#callback}，退款后刷新支付单走 {@code PayOrderService#refreshRefundInfo}；</li>
 *     <li>处理器只做本动作的校验与调用编排，状态流转、事件广播、日志落库统一走
 *         {@code io.zz.ecs.pay.support} 下的支撑类；渠道报文交互走 {@code PayChannelProcessor} 适配器；</li>
 *     <li>动作参数：统一入口的请求体平铺传入，处理器用 {@code context.params(XxxParam.class)}
 *         声明自己需要的字段（未知字段忽略），新增参数不需要改公共请求模型；</li>
 *     <li>新增动作时：在本包加处理器 → 在 Action 增加枚举项，无需改动其它处理器。</li>
 * </ul>
 */
package io.zz.ecs.pay.processor.impl;
