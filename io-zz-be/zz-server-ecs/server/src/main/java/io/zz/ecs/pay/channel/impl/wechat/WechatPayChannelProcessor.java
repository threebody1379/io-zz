package io.zz.ecs.pay.channel.impl.wechat;

import io.zz.mdm.store.MdmStoreApi;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.entity.config.IPayChannelConfig;
import io.zz.ecs.pay.entity.config.WechatChannelConfig;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.channel.PayHttpClient;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 微信支付适配器（APIv3）。
 * <ul>
 *     <li>主扫：{@code /v3/pay/transactions/native} 返回 code_url；</li>
 *     <li>线上：jsapi（公众号 / 小程序）、app、h5 下单后返回前端唤起参数；</li>
 *     <li>被扫：{@code /v3/pay/transactions/codepay} 同步返回 trade_state；</li>
 *     <li>查单 / 关单 / 撤销 / 退款；</li>
 *     <li>回调：行内验签（Wechatpay-* 头 + 平台公钥）后 AES-256-GCM 解密 resource。</li>
 * </ul>
 * 金额单位为分：本适配器统一在边界处做「元 ↔ 分」换算，内部只用元。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WechatPayChannelProcessor implements PayChannelProcessor {

    private final MdmStoreApi mdmStoreApi;

    /** 按支付单的门店ID回查主数据门店档案（编码即渠道门店号；支付单不落编码 / 名称快照） */
    private MdmStoreApi.StoreVO store(PayOrder order) {
        return order.getStoreId() == null || order.getStoreId() <= 0
                ? null : mdmStoreApi.list(MdmStoreApi.ListReq.builder()
                        .ids(Set.of(order.getStoreId()))
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
    }

    private static final String DEFAULT_BASE_URL = "https://api.mch.weixin.qq.com";
    private static final String CURRENCY = "CNY";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter EXPIRE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private static final String PATH_NATIVE = "/v3/pay/transactions/native";
    private static final String PATH_JSAPI = "/v3/pay/transactions/jsapi";
    private static final String PATH_APP = "/v3/pay/transactions/app";
    private static final String PATH_H5 = "/v3/pay/transactions/h5";
    private static final String PATH_CODE_PAY = "/v3/pay/transactions/codepay";
    private static final String PATH_QUERY = "/v3/pay/transactions/out-trade-no/{outTradeNo}";
    private static final String PATH_CLOSE = "/v3/pay/transactions/out-trade-no/{outTradeNo}/close";
    private static final String PATH_REVERSE = "/v3/pay/transactions/out-trade-no/{outTradeNo}/reverse";
    private static final String PATH_REFUND = "/v3/refund/domestic/refunds";

    @Override
    public PayChannel.Type supportType() {
        return PayChannel.Type.WECHAT;
    }

    @Override
    public PrepayResult prepay(PayOrder order, PayChannel channel, PrepayContext context, LogWriter logWriter) {
        WechatChannelConfig config = config(channel);
        String callbackUrl = callbackUrl(order.getCallbackUrl(), config);
        Map<String, Object> body = baseOrderBody(order, config, callbackUrl);

        return switch (channel.getScene()) {
            case NATIVE -> {
                Map<String, Object> resp = post(config, PATH_NATIVE, body, "主扫下单", logWriter);
                String codeUrl = str(resp, "code_url");
                Zssert.checkStringNotEmpty(codeUrl, "微信未返回二维码内容");
                Map<String, Object> payParams = new LinkedHashMap<>();
                payParams.put("codeUrl", codeUrl);
                yield PrepayResult.of("", payParams);
            }
            case JSAPI, MINI -> {
                Zssert.checkStringNotEmpty(context == null ? null : context.getOpenId(),
                        ResultCode.INVALID_PARAMS, "微信 JSAPI/小程序支付必须传 openId");
                body.put("payer", Map.of("openid", context.getOpenId()));
                Map<String, Object> resp = post(config, PATH_JSAPI, body, "JSAPI下单", logWriter);
                String prepayId = requireField(resp, "prepay_id", "微信未返回 prepay_id");
                yield PrepayResult.of("", WechatPayCrypto.jsapiPayParams(config, prepayId));
            }
            case APP -> {
                Map<String, Object> resp = post(config, PATH_APP, body, "APP下单", logWriter);
                String prepayId = requireField(resp, "prepay_id", "微信未返回 prepay_id");
                yield PrepayResult.of("", WechatPayCrypto.appPayParams(config, prepayId));
            }
            case H5 -> {
                body.put("scene_info", Map.of(
                        "payer_client_ip", clientIp(order, context),
                        "h5_info", Map.of("type", "Wap")));
                Map<String, Object> resp = post(config, PATH_H5, body, "H5下单", logWriter);
                String h5Url = requireField(resp, "h5_url", "微信未返回 H5 支付链接");
                Map<String, Object> payParams = new LinkedHashMap<>();
                payParams.put("h5Url", h5Url);
                yield PrepayResult.of("", payParams);
            }
            default -> throw ResultCode.INVALID_PARAMS.toException(
                    "微信渠道不支持场景[%s]", channel.getScene());
        };
    }

    @Override
    public QueryResult micropay(PayOrder order, PayChannel channel, String authCode, LogWriter logWriter) {
        WechatChannelConfig config = config(channel);
        Zssert.checkStringNotEmpty(authCode, "用户付款码不能为空");

        Map<String, Object> body = baseOrderBody(order, config, callbackUrl(order.getCallbackUrl(), config));
        body.put("auth_code", authCode);
        body.put("scene_info", sceneInfo(order));
        Map<String, Object> resp = post(config, PATH_CODE_PAY, body, "付款码支付", logWriter);

        String tradeState = str(resp, "trade_state");
        log.info("微信付款码支付: payNo={}, tradeState={}", order.getPayNo(), tradeState);
        return QueryResult.of(toStatus(tradeState), str(resp, "transaction_id"),
                paidAmount(resp), payTime(resp), tradeState);
    }

    @Override
    public QueryResult query(PayOrder order, PayChannel channel, LogWriter logWriter) {
        WechatChannelConfig config = config(channel);
        String url = baseUrl(config) + "/v3/pay/transactions/out-trade-no/" + order.getPayNo()
                + "?mchid=" + config.getMchId();
        PayHttpClient.Response response = PayHttpClient.get(url, PATH_QUERY,
                WechatPayCrypto.authHeaders(config, "GET", "/v3/pay/transactions/out-trade-no/" + order.getPayNo()
                        + "?mchid=" + config.getMchId(), ""), logWriter);

        Map<String, Object> resp = parse(response.body());
        // 渠道无此单：视为未支付，由调用方决定是否关单
        if (response.status() == 404 || "ORDER_NOT_EXIST".equals(str(resp, "code"))) {
            return QueryResult.of(PayOrder.Status.INIT, order.getPayNo(), null, null, "ORDER_NOT_EXIST");
        }
        if (!response.isOk()) {
            throw channelError("查单", resp);
        }
        String tradeState = str(resp, "trade_state");
        return QueryResult.of(toStatus(tradeState), str(resp, "transaction_id"),
                paidAmount(resp), payTime(resp), tradeState);
    }

    @Override
    public void reverse(PayOrder order, PayChannel channel, LogWriter logWriter) {
        WechatChannelConfig config = config(channel);
        String url = baseUrl(config) + "/v3/pay/transactions/out-trade-no/" + order.getPayNo() + "/reverse";
        String body = JsonUtil.toJsonString(Map.of("mchid", config.getMchId()));
        PayHttpClient.Response response = PayHttpClient.postJson(url, PATH_REVERSE,
                WechatPayCrypto.authHeaders(config, "POST", "/v3/pay/transactions/out-trade-no/" + order.getPayNo() + "/reverse", body),
                body, logWriter);
        if (!response.isOk()) {
            throw channelError("撤销", parse(response.body()));
        }
    }

    @Override
    public void close(PayOrder order, PayChannel channel, LogWriter logWriter) {
        WechatChannelConfig config = config(channel);
        String url = baseUrl(config) + "/v3/pay/transactions/out-trade-no/" + order.getPayNo() + "/close";
        String body = JsonUtil.toJsonString(Map.of("mchid", config.getMchId()));
        PayHttpClient.Response response = PayHttpClient.postJson(url, PATH_CLOSE,
                WechatPayCrypto.authHeaders(config, "POST", "/v3/pay/transactions/out-trade-no/" + order.getPayNo() + "/close", body),
                body, logWriter);
        if (!response.isOk()) {
            throw channelError("关单", parse(response.body()));
        }
    }

    @Override
    public RefundResult refund(PayRefund refund, PayOrder order, PayChannel channel, LogWriter logWriter) {
        WechatChannelConfig config = config(channel);

        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("refund", toFen(refund.getRefundAmount()));
        amount.put("total", toFen(Optional.ofNullable(refund.getOrderAmount()).orElse(order.getAmount())));
        amount.put("currency", CURRENCY);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("out_trade_no", order.getPayNo());
        body.put("out_refund_no", refund.getRefundNo());
        body.put("reason", truncate(Optional.ofNullable(refund.getReason()).orElse("业务退款"), 80));
        body.put("amount", amount);
        String refundCallbackUrl = Optional.ofNullable(refund.getCallbackUrl())
                .filter(StringUtils::hasText).orElse(config.getCallbackUrl());
        if (StringUtils.hasText(refundCallbackUrl)) {
            body.put("notify_url", refundCallbackUrl);
        }

        Map<String, Object> resp = post(config, PATH_REFUND, body, "退款", logWriter);
        String channelRefundNo = str(resp, "refund_id");
        String status = str(resp, "status");
        log.info("微信退款: refundNo={}, status={}", refund.getRefundNo(), status);
        // SUCCESS 已退 / PROCESSING 已受理（余额不足等异步完成）；其余视为渠道拒绝
        if ("SUCCESS".equals(status) || "PROCESSING".equals(status)) {
            return RefundResult.accepted(Optional.ofNullable(channelRefundNo).orElse(""));
        }
        return RefundResult.rejected(Optional.ofNullable(str(resp, "message")).orElse("微信退款未受理: " + status));
    }

    @Override
    public boolean verifyCallback(Map<String, String> headers, String body, PayChannel channel, String sign) {
        return WechatPayCrypto.verifyCallback(config(channel), headers, body);
    }

    /**
     * 微信签名在 {@code Wechatpay-Signature} 头里，取值口径与 {@link WechatPayCrypto} 验签一致。
     */
    @Override
    public String extractSign(Map<String, String> headers, String body, PayChannel channel) {
        if (headers == null) {
            return null;
        }
        // 框架注入的 header Map 是否大小写敏感取决于容器实现，这里统一忽略大小写
        return headers.entrySet().stream()
                .filter(e -> "Wechatpay-Signature".equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    @Override
    public CallbackData parseCallback(Map<String, String> headers, String body, PayChannel channel) {
        WechatChannelConfig config = config(channel);
        Map<String, Object> callback = parse(body);
        String eventType = str(callback, "event_type");
        Map<String, Object> resource = asMap(callback.get("resource"));
        // resource.algorithm 固定为 AEAD_AES_256_GCM：先校验算法再解密，
        // 否则攻击者可诱导使用其它（弱）算法，形成算法混淆攻击面
        Zssert.check("AEAD_AES_256_GCM".equals(str(resource, "algorithm")), ResultCode.INVALID_PARAMS,
                "不支持的回调解密算法[%s]", str(resource, "algorithm"));
        String plain = WechatPayCrypto.decryptResource(config,
                str(resource, "ciphertext"), str(resource, "associated_data"), str(resource, "nonce"));
        Map<String, Object> data = parse(plain);
        log.info("微信回调解密: eventType={}, payNo={}", eventType, str(data, "out_trade_no"));

        // 归属校验：微信支付平台公钥是平台级密钥，别的商户用同一把公钥验签同样会通过，
        // 若不比对 appid / mchid，任意商户的合法签名通知都能被我方当成自己的结果处理
        String notifyAppId = str(data, "appid");
        String notifyMchId = str(data, "mchid");
        Zssert.check(!StringUtils.hasText(notifyAppId) || notifyAppId.equals(config.getAppId()),
                ResultCode.INVALID_PARAMS, "回调 appid[%s]与渠道[%s]配置不一致", notifyAppId, channel.getCode());
        Zssert.check(!StringUtils.hasText(notifyMchId) || notifyMchId.equals(config.getMchId()),
                ResultCode.INVALID_PARAMS, "回调 mchid[%s]与渠道[%s]配置不一致", notifyMchId, channel.getCode());

        boolean refund = eventType != null && eventType.startsWith("REFUND");
        Map<String, Object> amount = asMap(data.get("amount"));
        // 通知金额取订单金额 total：payer_total 是扣除商家优惠后的实付，与订单金额不等，
        // 若用它做金额校验会导致有优惠的订单回调全部失败
        BigDecimal callbackAmount = refund
                ? fenToYuan(str(amount, "refund"))
                : fenToYuan(str(amount, "total"));
        boolean success = refund
                ? "SUCCESS".equals(str(data, "refund_status"))
                : "SUCCESS".equals(str(data, "trade_state"));

        return CallbackData.builder()
                .refund(refund)
                .payNo(str(data, "out_trade_no"))
                .refundNo(refund ? str(data, "out_refund_no") : null)
                .success(success)
                .amount(callbackAmount)
                .channelOrderNo(str(data, "transaction_id"))
                .channelRefundNo(refund ? str(data, "refund_id") : null)
                // 微信通知ID：同一事件重复投递时保持不变，可直接作为幂等键
                .channelCallbackNo(str(callback, "id"))
                .callbackTime(parseTime(str(callback, "create_time")))
                .eventType(eventType)
                .build();
    }

    // ------------------------------------------------------------------ 报文构造

    private Map<String, Object> baseOrderBody(PayOrder order, WechatChannelConfig config, String callbackUrl) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("appid", config.getAppId());
        body.put("mchid", config.getMchId());
        body.put("description", truncate(Optional.ofNullable(order.getSubject()).orElse("商品支付"), 127));
        body.put("out_trade_no", order.getPayNo());
        body.put("notify_url", callbackUrl);
        body.put("attach", Optional.ofNullable(order.getBizNo()).orElse(""));
        body.put("amount", Map.of("total", toFen(order.getAmount()), "currency", CURRENCY));
        if (order.getExpireTime() != null) {
            body.put("time_expire", order.getExpireTime().atZone(ZONE).format(EXPIRE_FORMATTER));
        }
        return body;
    }

    /**
     * 线下场景信息：付款码支付要求上报客户端IP，终端号与门店用于风控与对账。
     * <p>
     * 支付单只存 store_id，门店号（{@code store_info.id}）与名称按 ID 回查主数据 md_store，
     * 不再依赖支付单上的编码 / 名称快照。
     */
    private Map<String, Object> sceneInfo(PayOrder order) {
        Map<String, Object> scene = new LinkedHashMap<>();
        scene.put("payer_client_ip", Optional.ofNullable(order.getClientIp())
                .filter(StringUtils::hasText).orElse("127.0.0.1"));
        if (StringUtils.hasText(order.getTerminalNo())) {
            scene.put("device_id", order.getTerminalNo());
        }
        MdmStoreApi.StoreVO store = store(order);
        if (store != null && StringUtils.hasText(store.getCode())) {
            Map<String, Object> storeInfo = new LinkedHashMap<>();
            storeInfo.put("id", store.getCode());
            storeInfo.put("name", Optional.ofNullable(store.getName())
                    .filter(StringUtils::hasText).orElse(store.getCode()));
            scene.put("store_info", storeInfo);
        }
        return scene;
    }

    // ------------------------------------------------------------------ HTTP

    private Map<String, Object> post(WechatChannelConfig config, String path, Map<String, Object> body,
                                     String action, LogWriter logWriter) {
        String json = JsonUtil.toJsonString(body);
        PayHttpClient.Response response = PayHttpClient.postJson(baseUrl(config) + path, path,
                WechatPayCrypto.authHeaders(config, "POST", path, json), json, logWriter);
        Map<String, Object> resp = parse(response.body());
        if (!response.isOk()) {
            throw channelError(action, resp);
        }
        return resp;
    }

    // ------------------------------------------------------------------ 归一化

    /**
     * 微信 trade_state → 支付中心状态。
     */
    private PayOrder.Status toStatus(String tradeState) {
        if (tradeState == null) {
            return PayOrder.Status.PAYING;
        }
        return switch (tradeState) {
            case "SUCCESS", "REFUND" -> PayOrder.Status.SUCCESS;
            case "USERPAYING" -> PayOrder.Status.USER_PAYING;
            case "NOTPAY" -> PayOrder.Status.INIT;
            case "CLOSED", "REVOKED" -> PayOrder.Status.CLOSED;
            case "PAYERROR" -> PayOrder.Status.FAILED;
            default -> PayOrder.Status.PAYING;
        };
    }

    /**
     * 渠道实付金额（优先 payer_total，即用户实际支付，含优惠后的口径）。
     */
    private BigDecimal paidAmount(Map<String, Object> resp) {
        Map<String, Object> amount = asMap(resp.get("amount"));
        if (amount.isEmpty()) {
            return null;
        }
        String fen = Optional.ofNullable(str(amount, "payer_total")).orElse(str(amount, "total"));
        return fenToYuan(fen);
    }

    private LocalDateTime payTime(Map<String, Object> resp) {
        return parseTime(str(resp, "success_time"));
    }

    // ------------------------------------------------------------------ 工具

    private WechatChannelConfig config(PayChannel channel) {
        IPayChannelConfig config = channel.typedConfig();
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "渠道[%s]参数不能为空", channel.getCode());
        return (WechatChannelConfig) config;
    }

    private String baseUrl(WechatChannelConfig config) {
        return StringUtils.hasText(config.getApiBaseUrl()) ? config.getApiBaseUrl() : DEFAULT_BASE_URL;
    }

    private String callbackUrl(String orderCallbackUrl, WechatChannelConfig config) {
        String callbackUrl = Optional.ofNullable(orderCallbackUrl).filter(StringUtils::hasText)
                .orElse(config.getCallbackUrl());
        Zssert.checkStringNotEmpty(callbackUrl, ResultCode.INVALID_PARAMS, "微信支付异步通知地址不能为空");
        return callbackUrl;
    }

    private String clientIp(PayOrder order, PrepayContext context) {
        return Optional.ofNullable(context == null ? null : context.getClientIp())
                .filter(StringUtils::hasText)
                .orElse(Optional.ofNullable(order.getClientIp()).filter(StringUtils::hasText).orElse("127.0.0.1"));
    }

    private String requireField(Map<String, Object> resp, String key, String message) {
        String value = str(resp, key);
        Zssert.checkStringNotEmpty(value, ResultCode.INVALID_PARAMS, message);
        return value;
    }

    private BusinessException channelError(String action, Map<String, Object> resp) {
        String code = Optional.ofNullable(str(resp, "code")).orElse("");
        String message = Optional.ofNullable(str(resp, "message"))
                .orElse(Optional.ofNullable(str(resp, "detail")).orElse("未知错误"));
        return ResultCode.INVALID_PARAMS.toException("微信%s失败[%s]: %s", action, code, message);
    }

    private int toFen(BigDecimal yuan) {
        Zssert.checkNonNull(yuan, "金额不能为空");
        return yuan.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).intValueExact();
    }

    private BigDecimal fenToYuan(String fen) {
        if (!StringUtils.hasText(fen)) {
            return null;
        }
        try {
            return new BigDecimal(fen).movePointLeft(2);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String truncate(String text, int max) {
        return text != null && text.length() > max ? text.substring(0, max) : text;
    }

    private Map<String, Object> parse(String json) {
        if (!StringUtils.hasText(json)) {
            return Map.of();
        }
        try {
            Map<String, Object> map = JsonUtil.toMap(json);
            return map == null ? Map.of() : map;
        } catch (Exception e) {
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private String str(Map<String, Object> map, String key) {
        Object value = map == null ? null : map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private LocalDateTime parseTime(String time) {
        if (!StringUtils.hasText(time)) {
            return null;
        }
        try {
            return OffsetDateTime.parse(time).atZoneSameInstant(ZONE).toLocalDateTime();
        } catch (Exception e) {
            return null;
        }
    }
}
