package io.zz.ecs.pay.channel.impl.alipay;

import io.zz.mdm.store.MdmStoreApi;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.entity.config.AlipayChannelConfig;
import io.zz.ecs.pay.entity.config.IPayChannelConfig;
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
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * 支付宝适配器（开放平台网关，RSA2 签名）。
 * <ul>
 *     <li>主扫：{@code alipay.trade.precreate} 返回 qr_code；</li>
 *     <li>线上：{@code alipay.trade.create}（JSAPI / 小程序，需 buyer_id）、
 *         {@code alipay.trade.app.pay}（返回签名串）、{@code alipay.trade.wap.pay}（返回跳转链接）；</li>
 *     <li>被扫：{@code alipay.trade.pay}（scene=bar_code），同步返回 trade_no；</li>
 *     <li>查单 / 关单 / 撤销 / 退款；</li>
 *     <li>回调：form 报文验签（剔除 sign、sign_type 后按 key 排序拼接）。</li>
 * </ul>
 * 金额在本适配器内保持「元」字符串，与支付宝口径一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AlipayPayChannelProcessor implements PayChannelProcessor {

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

    private static final String DEFAULT_GATEWAY = "https://openapi.alipay.com/gateway.do";
    private static final String SUCCESS_CODE = "10000";
    /** 10003：等待用户付款（被扫轮询中间态） */
    private static final String WAIT_USER_PAY_CODE = "10003";
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter CALLBACK_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String M_PRECREATE = "alipay.trade.precreate";
    private static final String M_CREATE = "alipay.trade.create";
    private static final String M_APP_PAY = "alipay.trade.app.pay";
    private static final String M_WAP_PAY = "alipay.trade.wap.pay";
    private static final String M_PAY = "alipay.trade.pay";
    private static final String M_QUERY = "alipay.trade.query";
    private static final String M_CLOSE = "alipay.trade.close";
    private static final String M_CANCEL = "alipay.trade.cancel";
    private static final String M_REFUND = "alipay.trade.refund";

    @Override
    public PayChannel.Type supportType() {
        return PayChannel.Type.ALIPAY;
    }

    @Override
    public PrepayResult prepay(PayOrder order, PayChannel channel, PrepayContext context, LogWriter logWriter) {
        AlipayChannelConfig config = config(channel);
        String callbackUrl = callbackUrl(order.getCallbackUrl(), config);

        return switch (channel.getScene()) {
            case NATIVE -> {
                Map<String, Object> resp = invoke(config, M_PRECREATE,
                        baseBizContent(order), callbackUrl, "主扫下单", logWriter);
                String qrCode = str(resp, "qr_code");
                Zssert.checkStringNotEmpty(qrCode, ResultCode.INVALID_PARAMS, "支付宝未返回二维码内容");
                Map<String, Object> payParams = new LinkedHashMap<>();
                payParams.put("codeUrl", qrCode);
                yield PrepayResult.of("", payParams);
            }
            case JSAPI, MINI -> {
                Zssert.checkStringNotEmpty(context == null ? null : context.getBuyerId(),
                        ResultCode.INVALID_PARAMS, "支付宝 JSAPI/小程序支付必须传 buyerId");
                Map<String, Object> biz = baseBizContent(order);
                biz.put("buyer_id", context.getBuyerId());
                // trade.create 返回 trade_no，前端用 my.tradePay / AlipayJSBridge 唤起
                Map<String, Object> resp = invoke(config, M_CREATE, biz, callbackUrl, "JSAPI下单", logWriter);
                String tradeNo = str(resp, "trade_no");
                Map<String, Object> payParams = new LinkedHashMap<>();
                payParams.put("tradeNo", tradeNo);
                yield PrepayResult.of(tradeNo, payParams);
            }
            case APP -> {
                String orderString = buildAppOrderString(config, order, callbackUrl);
                Map<String, Object> payParams = new LinkedHashMap<>();
                payParams.put("orderString", orderString);
                yield PrepayResult.of("", payParams);
            }
            case H5 -> {
                String h5Url = buildWapUrl(config, order, callbackUrl, context);
                Map<String, Object> payParams = new LinkedHashMap<>();
                payParams.put("h5Url", h5Url);
                yield PrepayResult.of("", payParams);
            }
            default -> throw ResultCode.INVALID_PARAMS.toException(
                    "支付宝渠道不支持场景[%s]", channel.getScene());
        };
    }

    @Override
    public QueryResult micropay(PayOrder order, PayChannel channel, String authCode, LogWriter logWriter) {
        AlipayChannelConfig config = config(channel);
        Zssert.checkStringNotEmpty(authCode, "用户付款码不能为空");

        Map<String, Object> biz = baseBizContent(order);
        biz.put("scene", "bar_code");
        biz.put("auth_code", authCode);
        biz.put("timeout_express", "5m");
        // 门店信息：线下被扫必填（支付宝据此做门店对账），门店号按 store_id 回查档案
        MdmStoreApi.StoreVO store = store(order);
        if (store != null && StringUtils.hasText(store.getCode())) {
            biz.put("store_id", store.getCode());
        }
        Map<String, Object> resp = invokeOrNull(config, M_PAY, biz,
                callbackUrl(order.getCallbackUrl(), config), "付款码支付", logWriter);
        if (resp == null) {
            // 10003：渠道已受理、等待用户输密，需要轮询查单确认
            return QueryResult.of(PayOrder.Status.USER_PAYING, "", null, null, "WAIT_USER_PAY");
        }
        String tradeNo = str(resp, "trade_no");
        log.info("支付宝付款码支付: payNo={}, tradeNo={}", order.getPayNo(), tradeNo);
        return QueryResult.of(PayOrder.Status.SUCCESS, Optional.ofNullable(tradeNo).orElse(""),
                amount(resp, "buyer_pay_amount", order.getAmount()),
                parseTime(str(resp, "gmt_payment")), "TRADE_SUCCESS");
    }

    @Override
    public QueryResult query(PayOrder order, PayChannel channel, LogWriter logWriter) {
        AlipayChannelConfig config = config(channel);
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", order.getPayNo());

        Map<String, Object> resp = invokeOrNull(config, M_QUERY, biz, null, "查单", logWriter);
        if (resp == null) {
            // 渠道无此单（ACQ.TRADE_NOT_EXIST）：视为未支付
            return QueryResult.of(PayOrder.Status.INIT, order.getPayNo(), null, null, "TRADE_NOT_EXIST");
        }
        String tradeStatus = str(resp, "trade_status");
        return QueryResult.of(toStatus(tradeStatus),
                Optional.ofNullable(str(resp, "trade_no")).orElse(order.getPayNo()),
                amount(resp, "buyer_pay_amount", null),
                parseTime(str(resp, "gmt_payment")), tradeStatus);
    }

    @Override
    public void reverse(PayOrder order, PayChannel channel, LogWriter logWriter) {
        AlipayChannelConfig config = config(channel);
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", order.getPayNo());
        // 渠道无此单视为撤销成功：撤销本身是幂等收尾动作
        invokeOrNull(config, M_CANCEL, biz, null, "撤销", logWriter);
    }

    @Override
    public void close(PayOrder order, PayChannel channel, LogWriter logWriter) {
        AlipayChannelConfig config = config(channel);
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", order.getPayNo());
        invokeOrNull(config, M_CLOSE, biz, null, "关单", logWriter);
    }

    @Override
    public RefundResult refund(PayRefund refund, PayOrder order, PayChannel channel, LogWriter logWriter) {
        AlipayChannelConfig config = config(channel);

        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", order.getPayNo());
        biz.put("refund_amount", refund.getRefundAmount().setScale(2, RoundingMode.HALF_UP).toPlainString());
        // out_request_no 是支付宝的退款幂等键：同一笔退款重复请求只会退一次
        biz.put("out_request_no", refund.getRefundNo());
        biz.put("refund_reason", Optional.ofNullable(refund.getReason()).orElse("业务退款"));

        Map<String, Object> resp = invoke(config, M_REFUND, biz, null, "退款", logWriter);
        String tradeNo = str(resp, "trade_no");
        log.info("支付宝退款: refundNo={}, fundChange={}", refund.getRefundNo(), str(resp, "fund_change"));
        return RefundResult.accepted(Optional.ofNullable(tradeNo).orElse(""));
    }

    @Override
    public boolean verifyCallback(Map<String, String> headers, String body, PayChannel channel, String sign) {
        return AlipaySigner.verifyCallback(config(channel), body);
    }

    /**
     * 支付宝签名在报文 {@code sign} 字段里（form / JSON 均可），由 {@link AlipaySigner#parseCallbackParams} 解析。
     */
    @Override
    public String extractSign(Map<String, String> headers, String body, PayChannel channel) {
        return AlipaySigner.parseCallbackParams(body).get("sign");
    }

    @Override
    public CallbackData parseCallback(Map<String, String> headers, String body, PayChannel channel) {
        AlipayChannelConfig config = config(channel);
        Map<String, String> params = AlipaySigner.parseCallbackParams(body);
        String outTradeNo = params.get("out_trade_no");
        String tradeStatus = params.get("trade_status");
        String outBizNo = params.get("out_biz_no");
        String refundFee = params.get("refund_fee");
        // 支付宝退款结果通知带 refund_fee + out_biz_no（即退款单号）
        boolean refund = StringUtils.hasText(refundFee) && StringUtils.hasText(outBizNo);

        // 归属校验：支付宝公钥是应用分发的公钥，若报文里的 app_id 与渠道配置不一致，
        // 说明这是别的应用的通知被投递到本渠道入口，必须拒绝
        String notifyAppId = params.get("app_id");
        Zssert.check(!StringUtils.hasText(notifyAppId) || notifyAppId.equals(config.getAppId()),
                ResultCode.INVALID_PARAMS, "回调 app_id[%s]与渠道[%s]配置不一致", notifyAppId, channel.getCode());

        boolean success = refund
                ? refundSuccess(params.get("refund_status"))
                : "TRADE_SUCCESS".equals(tradeStatus) || "TRADE_FINISHED".equals(tradeStatus);
        // TRADE_CLOSED（超时未付 / 全额退款后关闭）：属于「关闭」语义，不能当成支付失败处理
        boolean closed = !refund && "TRADE_CLOSED".equals(tradeStatus);
        BigDecimal callbackAmount = refund
                ? parseAmount(refundFee)
                : parseAmount(params.get("total_amount"));

        log.info("支付宝回调: payNo={}, tradeStatus={}, refund={}", outTradeNo, tradeStatus, refund);
        return CallbackData.builder()
                .refund(refund)
                .payNo(outTradeNo)
                .refundNo(refund ? outBizNo : null)
                .success(success)
                .closed(closed)
                .amount(callbackAmount)
                .channelOrderNo(params.get("trade_no"))
                // 支付宝退款无独立退款单号，用我方 out_request_no（即 refundNo）追溯即可
                .channelRefundNo("")
                .channelCallbackNo(params.get("notify_id"))
                .callbackTime(parseTime(params.get("notify_time")))
                .eventType(Optional.ofNullable(params.get("notify_type")).orElse(tradeStatus))
                .build();
    }

    /**
     * 退款通知的成功判定：带 {@code refund_status} 时按实际值判定（REFUND_SUCCESS 才算成功），
     * 不再假设「退款通知恒为成功」——支付宝同样会投递退款失败的结果，
     * 硬编码为成功会把失败退款记账为已退。
     * <p>
     * 字段缺失时维持旧行为（视为成功）并留痕：个别接口版本可能不带该字段，
     * 一旦 fail-closed 会让真实退款无法入账，代价高于接受一次误判。
     */
    private boolean refundSuccess(String refundStatus) {
        if (!StringUtils.hasText(refundStatus)) {
            log.warn("支付宝退款通知缺少 refund_status，按成功处理（若渠道实际投递了退款失败，需人工核对）");
            return true;
        }
        return "REFUND_SUCCESS".equals(refundStatus);
    }

    // ------------------------------------------------------------------ 报文构造

    private Map<String, Object> baseBizContent(PayOrder order) {
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", order.getPayNo());
        biz.put("total_amount", order.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString());
        biz.put("subject", truncate(Optional.ofNullable(order.getSubject()).orElse("商品支付"), 256));
        if (StringUtils.hasText(order.getBody())) {
            biz.put("body", truncate(order.getBody(), 128));
        }
        if (order.getExpireTime() != null) {
            long minutes = Duration.between(LocalDateTime.now(), order.getExpireTime()).toMinutes();
            biz.put("timeout_express", Math.max(minutes, 1) + "m");
        }
        return biz;
    }

    /**
     * APP 支付：返回给客户端 SDK 的完整签名串（参数未编码，sign 需 URL 编码）。
     */
    private String buildAppOrderString(AlipayChannelConfig config, PayOrder order, String callbackUrl) {
        Map<String, String> params = commonParams(config, M_APP_PAY, callbackUrl);
        params.put("biz_content", JsonUtil.toJsonString(baseBizContent(order)));
        return AlipaySigner.signedOrderString(config, params);
    }

    /**
     * H5 支付：返回可直接跳转的网关地址（参数逐个 URL 编码，签名基于未编码串）。
     */
    private String buildWapUrl(AlipayChannelConfig config, PayOrder order, String callbackUrl,
                               PrepayContext context) {
        Map<String, String> params = commonParams(config, M_WAP_PAY, callbackUrl);
        params.put("biz_content", JsonUtil.toJsonString(baseBizContent(order)));
        if (context != null && StringUtils.hasText(context.getReturnUrl())) {
            params.put("return_url", context.getReturnUrl());
        }
        return AlipaySigner.signedUrl(config, baseUrl(config), params);
    }

    private Map<String, String> commonParams(AlipayChannelConfig config, String method, String callbackUrl) {
        Map<String, String> params = new TreeMap<>();
        params.put("app_id", config.getAppId());
        params.put("method", method);
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TIMESTAMP));
        params.put("version", "1.0");
        if (StringUtils.hasText(callbackUrl)) {
            params.put("notify_url", callbackUrl);
        }
        return params;
    }

    // ------------------------------------------------------------------ HTTP

    /**
     * 调用网关：code=10000 返回业务节点，其余抛渠道异常。
     */
    private Map<String, Object> invoke(AlipayChannelConfig config, String method, Map<String, Object> biz,
                                       String callbackUrl, String action, LogWriter logWriter) {
        Map<String, Object> resp = invokeOrNull(config, method, biz, callbackUrl, action, logWriter);
        Zssert.checkNonNull(resp, "支付宝%s失败: %s", action, "网关未返回业务节点");
        return resp;
    }

    /**
     * 调用网关：返回 null 表示渠道明确「无此单 / 等待用户付款」，由调用方按语义处理。
     */
    private Map<String, Object> invokeOrNull(AlipayChannelConfig config, String method, Map<String, Object> biz,
                                             String callbackUrl, String action, LogWriter logWriter) {
        Map<String, String> params = commonParams(config, method, callbackUrl);
        params.put("biz_content", JsonUtil.toJsonString(biz));
        String form = AlipaySigner.signedForm(config, params);

        PayHttpClient.Response response = PayHttpClient.postForm(baseUrl(config), "/gateway.do",
                Map.of(), form, logWriter);
        Map<String, Object> root = parse(response.body());
        Map<String, Object> body = asMap(root.get(method.replace('.', '_') + "_response"));
        if (body.isEmpty()) {
            throw ResultCode.INVALID_PARAMS.toException("支付宝%s失败: 网关响应格式异常, status=%s",
                    action, response.status());
        }
        String code = str(body, "code");
        if (SUCCESS_CODE.equals(code)) {
            return body;
        }
        if (WAIT_USER_PAY_CODE.equals(code)) {
            return null;
        }
        // 订单不存在：查单/关单/撤销场景按「无此单」处理，避免被当成系统故障
        if ("ACQ.TRADE_NOT_EXIST".equals(str(body, "sub_code"))) {
            return null;
        }
        throw channelError(action, body);
    }

    // ------------------------------------------------------------------ 归一化

    private PayOrder.Status toStatus(String tradeStatus) {
        if (tradeStatus == null) {
            return PayOrder.Status.PAYING;
        }
        return switch (tradeStatus) {
            case "TRADE_SUCCESS", "TRADE_FINISHED" -> PayOrder.Status.SUCCESS;
            case "WAIT_BUYER_PAY" -> PayOrder.Status.INIT;
            case "TRADE_CLOSED" -> PayOrder.Status.CLOSED;
            default -> PayOrder.Status.PAYING;
        };
    }

    // ------------------------------------------------------------------ 工具

    private AlipayChannelConfig config(PayChannel channel) {
        IPayChannelConfig config = channel.typedConfig();
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "渠道[%s]参数不能为空", channel.getCode());
        return (AlipayChannelConfig) config;
    }

    private String baseUrl(AlipayChannelConfig config) {
        return StringUtils.hasText(config.getGateway()) ? config.getGateway() : DEFAULT_GATEWAY;
    }

    private String callbackUrl(String orderCallbackUrl, AlipayChannelConfig config) {
        return Optional.ofNullable(orderCallbackUrl).filter(StringUtils::hasText)
                .orElse(config.getCallbackUrl());
    }


    private BusinessException channelError(String action, Map<String, Object> body) {
        String code = Optional.ofNullable(str(body, "sub_code")).orElse(str(body, "code"));
        String message = Optional.ofNullable(str(body, "sub_msg")).orElse(str(body, "msg"));
        return ResultCode.INVALID_PARAMS.toException("支付宝%s失败[%s]: %s", action, code, message);
    }

    private BigDecimal amount(Map<String, Object> resp, String key, BigDecimal fallback) {
        BigDecimal value = parseAmount(str(resp, key));
        return value == null ? fallback : value;
    }

    private BigDecimal parseAmount(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return new BigDecimal(value);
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
            return LocalDateTime.parse(time, CALLBACK_TIME);
        } catch (Exception e) {
            return null;
        }
    }
}
