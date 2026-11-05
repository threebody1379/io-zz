package io.zz.ecs.pay.channel.impl.cash;

import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 现金支付渠道适配器：门店收银台现结，没有任何外部渠道接口，也不产生渠道流水。
 * <p>
 * 现金与扫码渠道共用支付中心单据模型：下单（prepay）即视为收款成功，
 * {@code PrepayProcessor} 据此把支付单直接推进到 SUCCESS 并广播 {@code PAY_ORDER_PAID}，
 * 订单侧再由 {@code OrderPaidHandler} 落一条 {@code payMethod=CASH} 的收款记录。
 * 这样「部分现金 + 部分扫码」只是同一笔订单下的多张支付单，退款 / 对账全部复用既有链路。
 * <p>
 * 现金不属于外部渠道，没有异步通知：{@link #verifyCallback} 一律拒绝，避免伪造通知。
 */
@Slf4j
@Component
public class CashPayChannelProcessor implements PayChannelProcessor {

    @Override
    public PayChannel.Type supportType() {
        return PayChannel.Type.CASH;
    }

    /**
     * 现金收款：无渠道交互，直接返回「已收款」。
     * <p>
     * 现金不可能出现支付中 / 待确认，因此不存在 USER_PAYING 轮询与撤销场景。
     */
    @Override
    public PrepayResult prepay(PayOrder order, PayChannel channel, PrepayContext context, LogWriter logWriter) {
        String channelOrderNo = "CASH" + order.getPayNo();

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("payNo", order.getPayNo());
        request.put("amount", order.getAmount());
        request.put("storeId", order.getStoreId());
        request.put("terminalNo", Optional.ofNullable(order.getTerminalNo()).orElse(""));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("code", "SUCCESS");
        response.put("message", "现金已收款");
        response.put("channelOrderNo", channelOrderNo);

        logWriter.path("/cash/v1/receipt");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(response));

        log.info("现金收款: payNo={}, amount={}, storeId={}",
                order.getPayNo(), order.getAmount(), order.getStoreId());
        return PrepayResult.paid(channelOrderNo);
    }

    /**
     * 现金无付款码语义。
     */
    @Override
    public QueryResult micropay(PayOrder order, PayChannel channel, String authCode, LogWriter logWriter) {
        throw ResultCode.INVALID_PARAMS.toException(
                "渠道[%s]为现金收款，不支持付款码支付", channel.getCode());
    }

    /**
     * 现金收款落单即成功，查单直接返回成功（用于漏推事件时的人工补偿）。
     */
    @Override
    public QueryResult query(PayOrder order, PayChannel channel, LogWriter logWriter) {
        String channelOrderNo = Optional.ofNullable(order.getChannelOrderNo())
                .filter(e -> !e.isBlank()).orElse("CASH" + order.getPayNo());

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("payNo", order.getPayNo());
        logWriter.path("/cash/v1/query");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(Map.of("code", "SUCCESS")));

        return QueryResult.of(PayOrder.Status.SUCCESS, channelOrderNo,
                Optional.ofNullable(order.getAmount()).orElse(BigDecimal.ZERO),
                LocalDateTime.now(), "SUCCESS");
    }

    /**
     * 现金已当场收妥，没有可撤销的渠道订单。
     */
    @Override
    public void reverse(PayOrder order, PayChannel channel, LogWriter logWriter) {
        log.info("现金渠道无需撤销: payNo={}", order.getPayNo());
    }

    /**
     * 现金已当场收妥，本地关单即可，无需通知渠道。
     */
    @Override
    public void close(PayOrder order, PayChannel channel, LogWriter logWriter) {
        log.info("现金渠道关单: payNo={}", order.getPayNo());
    }

    /**
     * 现金退款：由收银员线下退现，本地同步确认成功。
     */
    @Override
    public RefundResult refund(PayRefund refund, PayOrder order, PayChannel channel, LogWriter logWriter) {
        String channelRefundNo = "CASHR" + refund.getRefundNo();

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("refundNo", refund.getRefundNo());
        request.put("payNo", refund.getPayNo());
        request.put("refundAmount", refund.getRefundAmount());

        logWriter.path("/cash/v1/refund");
        logWriter.request(JsonUtil.toJsonString(request));
        logWriter.response(JsonUtil.toJsonString(Map.of("code", "SUCCESS", "channelRefundNo", channelRefundNo)));

        log.info("现金退款: refundNo={}, amount={}", refund.getRefundNo(), refund.getRefundAmount());
        return RefundResult.accepted(channelRefundNo);
    }

    /**
     * 现金无异步通知：一律拒绝，避免伪造通知改写单据状态。
     */
    @Override
    public boolean verifyCallback(Map<String, String> headers, String body, PayChannel channel, String sign) {
        return false;
    }

    @Override
    public String extractSign(Map<String, String> headers, String body, PayChannel channel) {
        return null;
    }
}
