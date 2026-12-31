package io.zz.ecs.pay.channel.impl.alipay;

import io.zz.ecs.pay.entity.config.AlipayChannelConfig;
import io.zz.ecs.pay.channel.PayRsa;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 支付宝专属的签名与报文格式处理。
 * <p>
 * 与微信的差异集中在这里，因此放在渠道包内而不是公共 support：
 * <ul>
 *     <li>待签名串为「剔除 sign / sign_type 后按参数名字典序拼接的 k=v&…」；</li>
 *     <li>请求以 form 提交，签名值 URL 编码后追加在末尾；H5 场景整串都要编码后拼成跳转 URL；</li>
 *     <li>回调报文是 form（URL 编码），验签前需先解码还原参数。</li>
 * </ul>
 */
@Slf4j
final class AlipaySigner {

    /** 回调 notify_time 允许的偏移（秒），防报文重放；与微信侧口径保持一致 */
    private static final long CALLBACK_TIME_TOLERANCE = 300L;

    /** 支付宝通知时间格式（GMT+8），如 2026-10-27 12:00:00 */
    private static final DateTimeFormatter NOTIFY_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private AlipaySigner() {
    }

    /**
     * 待签名串：剔除 sign / sign_type 与空值后按 key 字典序拼接。
     */
    static String signContent(Map<String, String> params) {
        return params.entrySet().stream()
                .filter(e -> !"sign".equals(e.getKey()) && !"sign_type".equals(e.getKey()))
                .filter(e -> StringUtils.hasText(e.getValue()))
                .sorted(Map.Entry.comparingByKey())
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("&"));
    }

    /**
     * 网关 POST 表单体：签名基于未编码串，提交时每个值都要 URL 编码。
     * <p>
     * 不能直接提交未编码串：biz_content 里的 subject 由业务方传入，一旦含 {@code &} 或 {@code =}
     * 就会被网关当成分隔符，导致报文解析错误或验签失败。
     */
    static String signedForm(AlipayChannelConfig config, Map<String, String> params) {
        String sign = PayRsa.sign(config.getPrivateKey(), signContent(params));
        String encoded = params.entrySet().stream()
                .filter(e -> StringUtils.hasText(e.getValue()))
                .map(e -> e.getKey() + "=" + urlEncode(e.getValue()))
                .collect(Collectors.joining("&"));
        return encoded + "&sign=" + urlEncode(sign);
    }

    /**
     * APP 唤起签名串：参数保持原始值（由支付宝 SDK 内部编码），只有 sign 做 URL 编码。
     */
    static String signedOrderString(AlipayChannelConfig config, Map<String, String> params) {
        String content = signContent(params);
        String sign = PayRsa.sign(config.getPrivateKey(), content);
        return content + "&sign=" + urlEncode(sign);
    }

    /**
     * 签名后的跳转 URL：每个参数值都需 URL 编码（H5 支付）。
     */
    static String signedUrl(AlipayChannelConfig config, String gateway, Map<String, String> params) {
        String sign = PayRsa.sign(config.getPrivateKey(), signContent(params));
        String query = params.entrySet().stream()
                .filter(e -> StringUtils.hasText(e.getValue()))
                .map(e -> e.getKey() + "=" + urlEncode(e.getValue()))
                .collect(Collectors.joining("&"));
        return gateway + "?" + query + "&sign=" + urlEncode(sign);
    }

    /**
     * 回调验签：解析 form / JSON 报文后用支付宝公钥验签。
     */
    static boolean verifyCallback(AlipayChannelConfig config, String body) {
        Map<String, String> params = parseCallbackParams(body);
        String receivedSign = params.get("sign");
        if (!StringUtils.hasText(receivedSign)) {
            log.warn("支付宝回调缺少签名字段");
            return false;
        }
        checkNotifyTime(params.get("notify_time"));
        return PayRsa.verify(config.getAlipayPublicKey(), signContent(params), receivedSign);
    }

    /**
     * 时间窗校验：报文被截获后可无限重放，时间窗是第一道廉价防线。
     * <p>
     * notify_time 缺失 / 无法解析时只告警不拦截：重放的最终兜底是 notify_id 幂等去重
     * （{@code pay_request_log.log_no} 唯一）与订单状态的 CAS 流转，二者已能阻止资金被重复处理；
     * 而 notify_time 是支付宝的可选实现细节，一旦个别版本不带该字段，
     * fail-closed 会让所有回调整体失败，代价远高于接受重放。
     */
    private static void checkNotifyTime(String notifyTime) {
        LocalDateTime time = parseNotifyTime(notifyTime);
        if (time == null) {
            log.warn("支付宝回调缺少可解析的 notify_time，跳过时间窗校验: notifyTime={}", notifyTime);
            return;
        }
        long skew = Math.abs(Duration.between(time, LocalDateTime.now()).toSeconds());
        if (skew > CALLBACK_TIME_TOLERANCE) {
            log.warn("支付宝回调时间超出窗口: notify_time={}, skew={}s", notifyTime, skew);
            throw io.zz.support.common.exception.ResultCode.INVALID_PARAMS
                    .toException("支付宝回调时间超出窗口[%ds]", skew);
        }
    }

    private static LocalDateTime parseNotifyTime(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim(), NOTIFY_TIME_FORMATTER);
        } catch (DateTimeParseException e) {
            log.warn("支付宝回调 notify_time 格式异常: {}", value);
            return null;
        }
    }

    /**
     * 解析回调报文：支付宝默认 form（URL 编码），也兼容 JSON 通知。
     */
    static Map<String, String> parseCallbackParams(String body) {
        Map<String, String> params = new LinkedHashMap<>();
        if (!StringUtils.hasText(body)) {
            return params;
        }
        String trimmed = body.trim();
        if (trimmed.startsWith("{")) {
            try {
                Map<String, Object> json = JsonUtil.toMap(trimmed);
                Optional.ofNullable(json).orElse(Map.of())
                        .forEach((k, v) -> params.put(k, v == null ? null : String.valueOf(v)));
            } catch (Exception e) {
                log.warn("支付宝回调 JSON 解析失败: {}", e.getMessage());
            }
            return params;
        }
        for (String pair : trimmed.split("&")) {
            int index = pair.indexOf('=');
            if (index <= 0) {
                continue;
            }
            params.put(decode(pair.substring(0, index)), decode(pair.substring(index + 1)));
        }
        return params;
    }

    static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }
}
