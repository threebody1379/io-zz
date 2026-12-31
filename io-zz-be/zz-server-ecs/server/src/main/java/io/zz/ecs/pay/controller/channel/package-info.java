/**
 * 渠道回调入口：一种渠道一个子包（{@code wechat} / {@code alipay}），各自维护回调路径与应答协议。
 * <p>
 * 分包原因：回调的差异几乎全在 HTTP 协议层——
 * <ul>
 *     <li>微信：路径 {@code /pay/callback/wechat/{channelCode}}，成功返回 HTTP 200 + JSON；
 *         失败必须返回非 200 才会重投；</li>
 *     <li>支付宝：路径 {@code /pay/callback/alipay/{channelCode}}，HTTP 恒为 200，
 *         仅以响应体 {@code success} / {@code failure} 判定是否重投。</li>
 * </ul>
 * 与协议无关的公共流程（定位渠道 → 验签 → 解析 → 幂等 → 状态流转）收敛在
 * {@link io.zz.ecs.pay.controller.channel.PayCallbackHandler}，新增渠道只需加一个 Controller。
 */
package io.zz.ecs.pay.controller.channel;
