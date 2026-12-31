package io.zz.ecs.pay.channel.impl.mock;

import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.entity.config.IPayChannelConfig;
import io.zz.ecs.pay.entity.config.MockChannelConfig;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 模拟支付渠道适配器：不产生真实资金流转，用于本地联调与端到端测试。
 * <p>
 * 微信 / 支付宝 / 银联适配器接入前，这三类渠道配置可以正常保存，
 * 但下单与退款会因缺少适配器而报错。
 * <p>
 * <b>仅本地 / 联调环境装配</b>：本适配器会把单据直接置为支付成功而无真实资金流入，
 * 一旦出现在生产环境等同于"免费收银"，因此默认不装配，必须由
 * {@code pay.mock-channel.enabled=true} 显式开启（生产环境务必关闭）。
 * 未装配时 MOCK 渠道在 {@code PayChannelService#getProcessorByCode} 处报"暂未接入适配器"，
 * 而不是悄悄退化为可用渠道。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "pay.mock-channel.enabled", havingValue = "true", matchIfMissing = false)
public class MockPayChannelProcessor implements PayChannelProcessor {

    /** 模拟渠道异步通知的签名请求头 */
    private static final String SIGN_HEADER = "Mock-Signature";

    @Override
    public PayChannel.Type supportType() {
        return PayChannel.Type.MOCK;
    }

    @Override
    public PrepayResult prepay(PayOrder order, PayChannel channel, PrepayContext context, LogWriter logWriter) {
        MockChannelConfig config = config(channel);
        // 被扫场景没有「前端唤起支付」语义，走 /micropay 而不是 /prepay
        Zssert.check(channel.getScene() != PayChannel.Scene.MICRO_PAY, ResultCode.INVALID_PARAMS,
                "渠道[%s]为被扫场景，请使用付款码支付接口", channel.getCode());
        String channelOrderNo = "MOCK" + order.getPayNo();

        Map<String, Object> payParams = new LinkedHashMap<>();
        payParams.put("channelOrderNo", channelOrderNo);
        payParams.put("payNo", order.getPayNo());
        payParams.put("amount", order.getAmount());
        payParams.put("payUrl", "mock://pay/" + order.getPayNo());
        payParams.put("autoSuccess", Boolean.TRUE.equals(config.getAutoSuccess()));
        // 主扫（NATIVE）：返回二维码内容，前端/收银台据此渲染二维码
        if (channel.getScene() == PayChannel.Scene.NATIVE) {
            payParams.put("codeUrl", "mock://pay/qr/" + order.getPayNo());
        }

        logWriter.path("/mock/v1/pay/unifiedorder");
        logWriter.request(JsonUtil.toJsonString(requestBody(order)));
        logWriter.response(JsonUtil.toJsonString(responseBody("SUCCESS", channelOrderNo, payParams)));

        log.info("mock prepay: payNo={}, scene={}, amount={}",
                order.getPayNo(), channel.getScene(), order.getAmount());
        return PrepayResult.of(channelOrderNo, payParams);
    }

    /**
     * 付款码支付（被扫）：autoSuccess=true 直接扣款成功，
     * 否则模拟用户输密中（USER_PAYING），须由 /query 轮询或异步通知确认。
     */
    @Override
    public QueryResult micropay(PayOrder order, PayChannel channel, String authCode, LogWriter logWriter) {
        MockChannelConfig config = config(channel);
        String channelOrderNo = "MOCK" + order.getPayNo();

        Map<String, Object> request = requestBody(order);
        // 付款码敏感：日志里只留掩码，明文不落任何持久化介质
        request.put("authCode", maskAuthCode(authCode));

        boolean paid = Boolean.TRUE.equals(config.getAutoSuccess());
        PayOrder.Status status = paid ? PayOrder.Status.SUCCESS : PayOrder.Status.USER_PAYING;
        // 报文 code 模拟渠道原始状态值（微信 trade_state 即为 USERPAYING），与本地枚举名无关
        String code = paid ? "SUCCESS" : "USERPAYING";
        Map<String, Object> response = responseBody(code, channelOrderNo, Map.of());

        logWriter.path("/mock/v1/pay/micropay");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(response));

        log.info("mock micropay: payNo={}, result={}", order.getPayNo(), code);
        return QueryResult.of(status, channelOrderNo,
                paid ? order.getAmount() : null,
                paid ? LocalDateTime.now() : null,
                code);
    }

    @Override
    public QueryResult query(PayOrder order, PayChannel channel, LogWriter logWriter) {
        MockChannelConfig config = config(channel);
        String channelOrderNo = Optional.ofNullable(order.getChannelOrderNo())
                .filter(StringUtils::hasText).orElse("MOCK" + order.getPayNo());

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("outTradeNo", order.getPayNo());

        // autoSuccess=true 时模拟「渠道已支付但异步通知未到达」，用于验证 /query 补单链路
        boolean paid = Boolean.TRUE.equals(config.getAutoSuccess());
        PayOrder.Status status = paid ? PayOrder.Status.SUCCESS : PayOrder.Status.PAYING;
        Map<String, Object> response = responseBody(
                paid ? "TRADE_SUCCESS" : "NOTPAY", channelOrderNo, Map.of());

        logWriter.path("/mock/v1/pay/query");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(response));

        log.info("mock query: payNo={}, tradeState={}", order.getPayNo(), response.get("code"));
        return QueryResult.of(status, channelOrderNo,
                paid ? order.getAmount() : null,
                paid ? LocalDateTime.now() : null,
                String.valueOf(response.get("code")));
    }

    @Override
    public void close(PayOrder order, PayChannel channel, LogWriter logWriter) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("outTradeNo", order.getPayNo());
        request.put("channelOrderNo", Optional.ofNullable(order.getChannelOrderNo()).orElse(""));

        logWriter.path("/mock/v1/pay/close");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(responseBody("SUCCESS", "", Map.of())));
        log.info("mock close: payNo={}", order.getPayNo());
    }

    /**
     * 渠道撤销：autoSuccess=true 时模拟渠道已扣款成功，撤销会被拒绝，
     * 提示调用方先 /query 确认，避免把已支付单误置为关闭。
     */
    @Override
    public void reverse(PayOrder order, PayChannel channel, LogWriter logWriter) {
        MockChannelConfig config = config(channel);
        boolean paid = Boolean.TRUE.equals(config.getAutoSuccess());

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("outTradeNo", order.getPayNo());
        request.put("channelOrderNo", Optional.ofNullable(order.getChannelOrderNo()).orElse(""));

        logWriter.path("/mock/v1/pay/reverse");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(
                responseBody(paid ? "TRADE_PAID" : "SUCCESS", "", Map.of())));

        if (paid) {
            throw ResultCode.INVALID_PARAMS.toException(
                    "渠道订单[%s]已支付，不能撤销，请先查单确认", order.getPayNo());
        }
        log.info("mock reverse: payNo={}", order.getPayNo());
    }

    @Override
    public RefundResult refund(PayRefund refund, PayOrder order, PayChannel channel, LogWriter logWriter) {
        String channelRefundNo = "MOCKR" + refund.getRefundNo();

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("outRefundNo", refund.getRefundNo());
        request.put("outTradeNo", Optional.ofNullable(refund.getPayNo()).orElse(""));
        request.put("refundAmount", refund.getRefundAmount());
        request.put("totalAmount", Optional.ofNullable(refund.getOrderAmount()).orElse(null));

        logWriter.path("/mock/v1/refund/apply");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(responseBody("SUCCESS", channelRefundNo, Map.of())));

        log.info("mock refund: refundNo={}, amount={}", refund.getRefundNo(), refund.getRefundAmount());
        return RefundResult.accepted(channelRefundNo);
    }

    @Override
    public boolean verifyCallback(Map<String, String> headers, String body, PayChannel channel, String sign) {
        MockChannelConfig config = config(channel);
        // 缺省拒绝：配置缺失一律按验签失败处理。若像以前那样「未配密钥即放行」，
        // 任何人 POST 一份带 out_trade_no 的报文就能把订单置为已支付 / 已退款
        if (!StringUtils.hasText(config.getSignKey()) || !StringUtils.hasText(sign)) {
            log.warn("模拟渠道回调缺少签名信息，拒绝通知: channel={}", channel.getCode());
            return false;
        }
        // 恒定时间比较，避免时序侧信道
        return MessageDigest.isEqual(config.getSignKey().getBytes(StandardCharsets.UTF_8),
                sign.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 模拟渠道签名在 {@code Mock-Signature} 头里。
     */
    @Override
    public String extractSign(Map<String, String> headers, String body, PayChannel channel) {
        if (headers == null) {
            return null;
        }
        // 框架注入的 header Map 是否大小写敏感取决于容器实现，这里统一忽略大小写
        return headers.entrySet().stream()
                .filter(e -> SIGN_HEADER.equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    /**
     * 模拟渠道下单请求报文。
     */
    private Map<String, Object> requestBody(PayOrder order) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("outTradeNo", order.getPayNo());
        body.put("amount", order.getAmount());
        body.put("subject", Optional.ofNullable(order.getSubject()).orElse(""));
        body.put("bizType", Optional.ofNullable(order.getBizType()).orElse(""));
        body.put("bizNo", Optional.ofNullable(order.getBizNo()).orElse(""));
        body.put("callbackUrl", Optional.ofNullable(order.getCallbackUrl()).orElse(""));
        return body;
    }

    private Map<String, Object> responseBody(String code, String channelOrderNo, Map<String, Object> data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", "SUCCESS".equals(code) ? "成功" : code);
        body.put("channelOrderNo", channelOrderNo);
        body.put("data", data);
        return body;
    }

    /**
     * 付款码掩码：仅保留首尾各 4 位，避免明文进入日志。
     */
    private String maskAuthCode(String authCode) {
        if (!StringUtils.hasText(authCode)) {
            return "";
        }
        if (authCode.length() <= 8) {
            return "****";
        }
        return authCode.substring(0, 4) + "****" + authCode.substring(authCode.length() - 4);
    }

    private MockChannelConfig config(PayChannel channel) {
        IPayChannelConfig config = channel.typedConfig();
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "渠道[%s]参数不能为空", channel.getCode());
        return (MockChannelConfig) config;
    }
}
