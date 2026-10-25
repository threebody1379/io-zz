package io.zz.ecs.pay.controller.channel;

import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.service.PayRefundService;
import io.zz.support.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Optional;

/**
 * 渠道回调的统一处理逻辑：与 HTTP 无关，只负责「定位渠道 → 验签 → 解析 → 幂等 → 状态流转」。
 * <p>
 * 各渠道 Controller 只处理协议差异（路径、HTTP 状态码、应答报文格式），
 * 因此新增渠道时这里是唯一需要复用的部分。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayCallbackHandler {

    /** 回调处理结果：成功 / 失败原因 */
    public record CallbackResult(boolean success, String message) {
        public static CallbackResult ok() {
            return new CallbackResult(true, null);
        }

        public static CallbackResult fail(String message) {
            return new CallbackResult(false, message);
        }
    }

    private final PayChannelService payChannelService;
    private final PayOrderService payOrderService;
    private final PayRefundService payRefundService;

    /**
     * 处理一次渠道回调。
     *
     * @param type        回调入口对应的渠道类型（渠道类型与渠道配置不一致时拒绝，
     *                    防止把微信报文投递到支付宝入口）
     * @param channelCode 渠道编码（回调地址中的路径参数）
     * @param headers     HTTP 请求头（微信验签依赖 Wechatpay-* 头）
     * @param body        回调原文（验签必须基于原文，不能先解析再验签）
     * @param sourceIp    来源 IP
     */
    public CallbackResult handle(PayChannel.Type type, String channelCode, Map<String, String> headers,
                               String body, String sourceIp) {
        String rawBody = Optional.ofNullable(body).orElse("");
        try {
            PayChannelService.PayChannelVO channelVO = payChannelService.getProcessorByCode(channelCode);
            PayChannelService.PayChannelDTO channel = channelVO.getChannel();
            if (channel.getType() != type) {
                log.warn("渠道回调类型不匹配: pathType={}, channelType={}, channel={}",
                        type, channel.getType(), channelCode);
                return CallbackResult.fail("渠道类型不匹配");
            }
            PayChannelProcessor processor = channelVO.getProcessor();

            // 验签必须最先做：验签前的报文一律视为不可信。
            // 签名位置因渠道而异（微信在头、支付宝在报文），一律由适配器提取，HTTP 层不感知协议差异
            String sign = processor.extractSign(headers, rawBody, channel);
            if (!processor.verifyCallback(headers, rawBody, channel, sign)) {
                log.warn("渠道回调验签失败: channel={}, sourceIp={}", channelCode, sourceIp);
                return CallbackResult.fail("签名校验失败");
            }
            PayChannelProcessor.CallbackData data = processor.parseCallback(headers, rawBody, channel);
            if (data == null) {
                log.warn("渠道回调报文解析失败: channel={}", channelCode);
                return CallbackResult.fail("通知报文解析失败");
            }
            String callbackNo = Optional.ofNullable(data.getChannelCallbackNo())
                    .filter(StringUtils::hasText)
                    .orElseGet(() -> fallbackCallbackNo(channel, data));

            if (data.isRefund()) {
                payRefundService.callback(PayRefundService.CallbackReq.builder()
                        .refundNo(data.getRefundNo())
                        .channelCode(channel.getCode())
                        .success(data.getSuccess())
                        .refundAmount(data.getAmount())
                        .channelRefundNo(data.getChannelRefundNo())
                        .channelCallbackNo(callbackNo)
                        .headers(headers)
                        .body(rawBody)
                        .sign(sign)
                        .httpMethod("POST")
                        .sourceIp(sourceIp)
                        .callbackTime(data.getCallbackTime())
                        .build());
            } else {
                payOrderService.callback(PayOrderService.CallbackReq.builder()
                        .payNo(data.getPayNo())
                        .channelCode(channel.getCode())
                        .success(data.getSuccess())
                        .closed(data.isClosed())
                        .amount(data.getAmount())
                        .channelOrderNo(data.getChannelOrderNo())
                        .channelCallbackNo(callbackNo)
                        .headers(headers)
                        .body(rawBody)
                        .sign(sign)
                        .httpMethod("POST")
                        .sourceIp(sourceIp)
                        .callbackTime(data.getCallbackTime())
                        .build());
            }
            return CallbackResult.ok();
        } catch (Exception e) {
            // 业务异常是确定性失败（渠道不存在 / 单据不存在 / 报文归属不符 / 金额不符 / 状态冲突…），
            // 重投一万次也不会自愈：这里按成功应答让渠道停止投递，同时以 error 级别留痕告警，
            // 由异常单标记与人工核对兜底；若一律返回失败，渠道会按 25 小时策略反复投递，
            // 既放大流量又把真实问题埋在海量重投日志里。
            // 其余异常（DB 抖动 / 并发冲突 / 未知错误）才有重投价值，继续返回失败应答。
            if (e instanceof BusinessException) {
                log.error("渠道回调确定性失败，停止重投转人工: type={}, channel={}, sourceIp={}, msg={}",
                        type, channelCode, sourceIp, e.getMessage(), e);
                return CallbackResult.ok();
            }
            log.warn("渠道回调处理失败，等待重投: type={}, channel={}, sourceIp={}", type, channelCode, sourceIp, e);
            return CallbackResult.fail(Optional.ofNullable(e.getMessage()).orElse("处理失败"));
        }
    }

    /**
     * 渠道未提供通知ID时的兜底幂等键：同一单 + 同一通知时间视为同一事件。
     */
    private String fallbackCallbackNo(PayChannelService.PayChannelDTO channel,
                                    PayChannelProcessor.CallbackData data) {
        String bizNo = data.isRefund() ? data.getRefundNo() : data.getPayNo();
        String time = Optional.ofNullable(data.getCallbackTime()).map(Object::toString).orElse("-");
        return channel.getCode() + "-" + Optional.ofNullable(bizNo).orElse("-") + "-" + time;
    }
}
