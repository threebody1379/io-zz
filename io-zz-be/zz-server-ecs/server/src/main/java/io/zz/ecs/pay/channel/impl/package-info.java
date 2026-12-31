/**
 * 渠道适配器实现：一种渠道类型一个子包（{@code mock} / {@code wechat} / {@code alipay}）。
 * <p>
 * 分包规则：
 * <ul>
 *     <li>子包内放该渠道的适配器（实现 {@link io.zz.ecs.pay.channel.PayChannelProcessor}）；</li>
 *     <li>该渠道特有的签名、验签、报文加解密一并放在子包内且不对外暴露
 *         （如微信的 AES-256-GCM 回调解密、支付宝的 form 验签串拼装）；</li>
 *     <li>{@code io.zz.ecs.pay.channel} 放渠道无关能力：HTTP 调用（{@code PayHttpClient}）、RSA2 原语（{@code PayRsa}）；</li>
 *     <li>{@code io.zz.ecs.pay.support} 放动作公共支撑：请求日志采集（{@code PayRequestLogger}）；
 *         支付单动作的公共能力在 {@link io.zz.ecs.pay.processor.AbstractPayOrderProcessor} 基类里。</li>
 * </ul>
 * 新增渠道时：建子包 → 实现适配器 → 在 {@code PayChannel.Type} 增加枚举项，无需改动其它渠道。
 */
package io.zz.ecs.pay.channel.impl;
