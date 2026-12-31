package io.zz.ecs.pay.channel;

import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 支付渠道适配器：每种 {@link PayChannel.Type} 一个实现，由 {@code PayOrderService} /
 * {@code PayRefundService} 按渠道类型分发。
 * <p>
 * 适配器只负责与渠道交互（下单 / 关单 / 退款 / 通知验签）与填充 {@link LogWriter}，
 * 不做本地状态流转与日志落库；资金单据状态与请求日志落库一律由 Service 驱动。
 */
public interface PayChannelProcessor {

    /**
     * 支持的渠道类型，同一类型只允许一个实现。
     */
    PayChannel.Type supportType();

    /**
     * 渠道下单。
     *
     * @param order     支付订单（已落库，状态为 PAYING）
     * @param channel   支付渠道配置
     * @param context   下单上下文：线上场景的买家标识（微信 openid / 支付宝 buyer_id）、
     *                  H5 / APP 回跳地址、客户端IP、终端号
     * @param logWriter 请求日志采集器（适配器负责把 path / request / response 写进去）
     * @return 渠道下单结果（渠道交易号 + 前端唤起支付所需参数）
     */
    PrepayResult prepay(PayOrder order, PayChannel channel, PrepayContext context, LogWriter logWriter);

    /**
     * 付款码支付（被扫）：商户扫用户付款码后调用，渠道同步返回结果。
     * <p>
     * 返回 {@link PayOrder.Status#SUCCESS} 表示扣款成功；
     * {@link PayOrder.Status#USER_PAYING} 表示用户正在输密，必须由 {@link #query} 轮询或等待异步通知确认。
     *
     * @param authCode 用户付款码。<b>仅限内存传递，禁止落库、禁止写入请求日志明文。</b>
     */
    QueryResult micropay(PayOrder order, PayChannel channel, String authCode, LogWriter logWriter);

    /**
     * 渠道查单：主扫漏回调时补单、被扫 USER_PAYING 轮询、关单前确认渠道真实状态。
     *
     * @return 归一化的渠道交易结果
     */
    QueryResult query(PayOrder order, PayChannel channel, LogWriter logWriter);

    /**
     * 渠道撤销：被扫 USER_PAYING 超时或失败时撤销，避免用户重复付款后又扣款成功。
     */
    void reverse(PayOrder order, PayChannel channel, LogWriter logWriter);

    /**
     * 渠道关单。渠道不支持关单时可空实现（本地单据仍会置为 CLOSED）。
     */
    void close(PayOrder order, PayChannel channel, LogWriter logWriter);

    /**
     * 渠道退款。
     *
     * @param refund    退款单（已落库，状态为 REFUNDING）
     * @param order     原支付订单
     * @param channel   支付渠道配置
     * @param logWriter 请求日志采集器
     * @return 渠道退款结果
     */
    RefundResult refund(PayRefund refund, PayOrder order, PayChannel channel, LogWriter logWriter);

    /**
     * 渠道异步通知验签。
     *
     * @param headers 通知请求头
     * @param body    通知请求原文
     * @param channel 支付渠道配置
     * @param sign    业务侧解析出的签名（不同渠道取值位置不同，由 Service 归一化后传入）
     * @return 验签是否通过
     */
    boolean verifyCallback(Map<String, String> headers, String body, PayChannel channel, String sign);

    /**
     * 从渠道通知中提取签名值，供 {@link #verifyCallback} 与调用方共用。
     * <p>
     * 签名位置因渠道而异（微信在 {@code Wechatpay-Signature} 头、支付宝在报文字段、
     * 模拟渠道在自定义头），由各适配器解析，HTTP 层不感知渠道协议差异。
     *
     * @param headers 通知请求头
     * @param body    通知请求原文
     * @param channel 支付渠道配置
     * @return 归一化后的签名值；报文中不存在时返回 null（由 {@link #verifyCallback} 判定为验签失败）
     */
    default String extractSign(Map<String, String> headers, String body, PayChannel channel) {
        return null;
    }

    /**
     * 解析渠道异步通知原文，归一化为支付中心的内部结构。
     * <p>
     * 调用前须先通过 {@link #verifyCallback} 验签：解密 / 信任报文内容都以验签通过为前提。
     *
     * @return 归一化通知；渠道未提供解析（如模拟渠道）时返回 null
     */
    default CallbackData parseCallback(Map<String, String> headers, String body, PayChannel channel) {
        return null;
    }

    /**
     * 渠道请求日志采集器：适配器把实际交互的路径与报文回调给调用方，
     * 由调用方在 finally 里统一落 {@code pay_request_log}。
     * <p>
     * 写法参考 big-insurance 保单推送的 {@code InsuranceProvider.LogWriter}。
     */
    interface LogWriter {
        LogWriter EMPTY = new LogWriter() {
            @Override
            public void path(String path) {
            }

            @Override
            public void request(String request) {
            }

            @Override
            public void response(String response) {
            }
        };

        /** 渠道接口路径 */
        void path(String path);

        /** HTTP 方法（GET / POST），缺省按 POST 记录 */
        default void method(String method) {
        }

        /** 我方请求报文 */
        void request(String request);

        /** 渠道响应报文 */
        void response(String response);
    }

    /**
     * 渠道下单上下文：线上支付必需的买家标识与回跳地址，线下场景一般只用到客户端IP / 终端号。
     */
    @Getter
    @Builder
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class PrepayContext {
        /** 微信 JSAPI / 小程序支付的 payer.openid */
        private final String openId;
        /** 支付宝 JSAPI 支付的 buyer_id */
        private final String buyerId;
        /** 下单客户端IP（线下被扫的上报风控字段 / 线上 H5 场景必填） */
        private final String clientIp;
        /** H5 / APP 支付完成后的回跳地址 */
        private final String returnUrl;
        /** 收银终端号（为空时由调用方回退到订单的 terminalNo） */
        private final String deviceNo;

        public static PrepayContext empty() {
            return PrepayContext.builder().build();
        }

        public static PrepayContext of(String openId, String buyerId, String clientIp,
                                       String returnUrl, String deviceNo) {
            return PrepayContext.builder()
                    .openId(openId)
                    .buyerId(buyerId)
                    .clientIp(clientIp)
                    .returnUrl(returnUrl)
                    .deviceNo(deviceNo)
                    .build();
        }
    }

    /**
     * 渠道下单结果。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class PrepayResult {
        /** 渠道侧交易号 */
        private final String channelOrderNo;
        /** 前端唤起支付所需参数（如微信 prepay_id、支付宝 form 表单） */
        private final Map<String, Object> payParams;
        /**
         * 渠道是否已即时收款成功（现金等线下渠道）：true 时调用方直接把支付单推进到 SUCCESS，
         * 不再等待异步通知或查单。
         */
        private final boolean paid;

        public static PrepayResult of(String channelOrderNo, Map<String, Object> payParams) {
            return PrepayResult.builder()
                    .channelOrderNo(channelOrderNo)
                    .payParams(payParams)
                    .paid(false)
                    .build();
        }

        /**
         * 线下即时收款（现金）：下单即视为收款成功，无唤起参数。
         */
        public static PrepayResult paid(String channelOrderNo) {
            return PrepayResult.builder()
                    .channelOrderNo(channelOrderNo)
                    .payParams(Map.of())
                    .paid(true)
                    .build();
        }
    }

    /**
     * 渠道查单结果（已归一化为支付中心的订单状态）。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class QueryResult {
        /** 归一化后的支付状态：SUCCESS-已支付 / PAYING-支付中 / CLOSED-已关闭 / FAILED-支付失败 / INIT-未支付 */
        private final PayOrder.Status status;
        /** 渠道侧交易号 */
        private final String channelOrderNo;
        /** 渠道侧实付金额 */
        private final BigDecimal paidAmount;
        /** 渠道侧支付成功时间 */
        private final LocalDateTime payTime;
        /** 渠道返回说明（原始 trade_state 等） */
        private final String message;

        public static QueryResult of(PayOrder.Status status, String channelOrderNo,
                                     BigDecimal paidAmount, LocalDateTime payTime, String message) {
            return QueryResult.builder()
                    .status(status)
                    .channelOrderNo(channelOrderNo)
                    .paidAmount(paidAmount)
                    .payTime(payTime)
                    .message(message)
                    .build();
        }
    }

    /**
     * 渠道退款结果。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class RefundResult {
        /** 渠道退款单号 */
        private final String channelRefundNo;
        /** 渠道是否受理成功（同步结果，异步结果以 /callback 为准） */
        private final Boolean accepted;
        /** 渠道返回说明 */
        private final String message;

        public static RefundResult accepted(String channelRefundNo) {
            return RefundResult.builder()
                    .channelRefundNo(channelRefundNo)
                    .accepted(Boolean.TRUE)
                    .message("")
                    .build();
        }

        public static RefundResult rejected(String message) {
            return RefundResult.builder()
                    .channelRefundNo("")
                    .accepted(Boolean.FALSE)
                    .message(message)
                    .build();
        }
    }

    /**
     * 归一化后的渠道异步通知：支付与退款通知共用，用 {@link #refund} 区分。
     */
    @Getter
    @Builder
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class CallbackData {
        /** 是否退款通知（false 为支付通知） */
        private final boolean refund;
        /** 支付单号 */
        private final String payNo;
        /** 退款单号（refund=true 时必填） */
        private final String refundNo;
        /** 渠道通知的结果 */
        private final Boolean success;
        /** 是否为渠道关闭通知（如支付宝 TRADE_CLOSED）：true 时未支付单据置为关闭 */
        private final boolean closed;
        /** 渠道通知金额（元） */
        private final BigDecimal amount;
        /** 渠道侧交易号 */
        private final String channelOrderNo;
        /** 渠道侧退款号 */
        private final String channelRefundNo;
        /** 渠道通知ID（渠道侧唯一，用于幂等） */
        private final String channelCallbackNo;
        /** 渠道通知时间 */
        private final LocalDateTime callbackTime;
        /** 渠道事件类型（微信 event_type / 支付宝 callback_type），仅用于日志排障 */
        private final String eventType;
    }
}
