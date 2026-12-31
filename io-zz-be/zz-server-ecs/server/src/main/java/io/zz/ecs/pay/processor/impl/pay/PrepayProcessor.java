package io.zz.ecs.pay.processor.impl.pay;

import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.processor.AbstractPayOrderProcessor;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.support.PayRequestLogger;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 发起支付（主扫 / 线上唤起）：向渠道下单，把本地单据推进到 PAYING 并返回唤起参数。
 * <p>
 * 已支付单据幂等回显，不回渠道下单；被扫场景由 {@link MicropayProcessor} 处理。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PrepayProcessor extends AbstractPayOrderProcessor {
    private final PayOrderService payOrderService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        PayOrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);

        // 已支付直接幂等返回，不再向渠道下单
        if (order.getStatus().isPaid()) {
            return ProcessResult.success(order, Map.of("payParams",
                    Map.of("channelOrderNo", Optional.ofNullable(order.getChannelOrderNo()).orElse(""))));
        }
        Zssert.check(order.getStatus() == PayOrder.Status.INIT || order.getStatus() == PayOrder.Status.PAYING,
                ResultCode.INVALID_PARAMS, "支付订单[%s]当前状态[%s]不能发起支付",
                order.getPayNo(), order.getStatus().getDesc());
        Zssert.check(order.getExpireTime() == null || order.getExpireTime().isAfter(LocalDateTime.now()),
                ResultCode.INVALID_PARAMS, "支付订单[%s]已过期，请重新建单", order.getPayNo());

        // 发起支付必须校验启用状态（按编码查询不校验）
        PayChannelService.PayChannelVO channelVO = requireEnabledChannel(order.getChannelCode());
        PayChannelService.PayChannelDTO channel = channelVO.getChannel();
        // 被扫场景没有「前端唤起支付」语义，由 MICROPAY 动作同步扣款
        Zssert.check(channel.getScene() != PayChannel.Scene.MICRO_PAY, ResultCode.INVALID_PARAMS,
                "渠道[%s]为被扫场景，请使用付款码支付", channel.getCode());
        PayChannelProcessor processor = channelVO.getProcessor();
        // 买家标识 / 回跳地址只用于本次下单，不落库
        PayChannelProcessor.PrepayContext prepayContext = PayChannelProcessor.PrepayContext.of(
                param.getOpenId(), param.getBuyerId(), param.getClientIp(), param.getReturnUrl(), order.getTerminalNo());

        // 渠道下单 + 请求日志：无论成功失败都要留痕（日志独立事务，业务回滚不影响）
        PayRequestLogger logger = new PayRequestLogger();
        long start = System.currentTimeMillis();
        PayChannelProcessor.PrepayResult result;
        boolean success = false;
        String failedReason = null;
        try {
            result = processor.prepay(order, channel, prepayContext, logger);
            success = true;
        } catch (Exception e) {
            failedReason = Optional.ofNullable(e.getMessage()).orElse(e.getClass().getSimpleName());
            throw e;
        } finally {
            recordRequestLog(order, channel, PayRequestLog.Action.PREPAY, logger, start,
                    success, failedReason, context.getOperator());
        }

        // 状态用 CAS 推进：渠道回调可能在 prepay 期间已把单置为 SUCCESS，
        // 无条件 update 会把成功态打回支付中，这里改由允许的前置状态兜底
        String channelOrderNo = Optional.ofNullable(result.getChannelOrderNo())
                .filter(StringUtils::hasText).orElse(null);

        // 现金等线下渠道：下单即收款成功，直接把支付单推进到 SUCCESS，
        // 由 PAY_ORDER_PAID 事件回写订单收款记录，不再等待异步通知 / 查单
        if (result.isPaid()) {
            PayOrderDTO paid = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                    .order(PayOrder.builder()
                            .id(order.getId())
                            .status(PayOrder.Status.SUCCESS)
                            .paidAmount(order.getAmount())
                            .payTime(LocalDateTime.now())
                            .channelOrderNo(channelOrderNo)
                            .clientIp(param.getClientIp())
                            .build())
                    .allowedFrom(PayOrder.Status.SUCCESS.getPrev())
                    .scene("线下即时收款")
                    .operator(context.getOperator())
                    .build()).getOrder();
            Zssert.check(paid.getStatus() == PayOrder.Status.SUCCESS, ResultCode.INVALID_PARAMS,
                    "支付订单[%s]当前状态[%s]，并发操作已推进状态，本次收款未生效，请刷新后重试",
                    paid.getPayNo(), paid.getStatus().getDesc());
            Map<String, Object> paidData = new LinkedHashMap<>();
            paidData.put("paidAmount", paid.getPaidAmount());
            paidData.put("payTime", paid.getPayTime());
            return ProcessResult.success(paid, paidData);
        }

        PayOrderDTO prepaid = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                .order(PayOrder.builder()
                        .id(order.getId())
                        .status(PayOrder.Status.PAYING)
                        .channelOrderNo(channelOrderNo)
                        .clientIp(param.getClientIp())
                        .build())
                .allowedFrom(PayOrder.Status.PAYING.getPrev())
                .scene("发起支付")
                .operator(context.getOperator())
                .build()).getOrder();
        // CAS 没落到 PAYING：prepay 期间回调已推进了状态，不能把已支付态打回支付中
        Zssert.check(prepaid.getStatus() == PayOrder.Status.PAYING, ResultCode.INVALID_PARAMS,
                "支付订单[%s]当前状态[%s]，并发操作已推进状态，本次发起支付未生效，请刷新后重试",
                prepaid.getPayNo(), prepaid.getStatus().getDesc());
        // 额外返回：唤起参数 + 主扫二维码内容（NATIVE 时从 payParams 里提出来单独给）
        String codeUrl = Optional.ofNullable(result.getPayParams())
                .map(e -> e.get("codeUrl"))
                .map(String::valueOf)
                .filter(StringUtils::hasText)
                .orElse(null);
        Map<String, Object> data = new LinkedHashMap<>();
        if (result.getPayParams() != null) {
            data.put("payParams", result.getPayParams());
        }
        if (codeUrl != null) {
            data.put("codeUrl", codeUrl);
        }
        return ProcessResult.success(prepaid, data);
    }

    /**
     * 本动作参数（PREPAY）：只声明自己需要的字段。
     */
    @Data
    public static class Param {
        /** 下单客户端IP */
        private String clientIp;
        /** 微信 JSAPI / 小程序支付必填：用户 openid（仅内存传递，不落库） */
        private String openId;
        /** 支付宝 JSAPI 支付必填：用户 buyer_id（仅内存传递，不落库） */
        private String buyerId;
        /** H5 / APP 支付完成后的回跳地址 */
        private String returnUrl;
    }
}
