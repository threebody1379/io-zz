package io.zz.ecs.pay.processor.impl.pay;

import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.processor.AbstractPayOrderProcessor;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.support.PayRequestLogger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Optional;

/**
 * 主动查单：主扫漏回调的兜底，渠道已支付则本地补单；
 * 同时用于被扫 USER_PAYING 的轮询确认。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QueryOrderProcessor extends AbstractPayOrderProcessor {
    private final PayOrderService payOrderService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        PayOrderDTO order = context.requireOrder();

        PayChannelService.PayChannelVO channelVO = requireChannel(order.getChannelCode());
        PayChannelService.PayChannelDTO channel = channelVO.getChannel();
        PayChannelProcessor processor = channelVO.getProcessor();

        PayRequestLogger logger = new PayRequestLogger();
        long start = System.currentTimeMillis();
        PayChannelProcessor.QueryResult result;
        boolean success = false;
        String failedReason = null;
        try {
            result = processor.query(order, channel, logger);
            success = true;
        } catch (Exception e) {
            failedReason = Optional.ofNullable(e.getMessage()).orElse(e.getClass().getSimpleName());
            throw e;
        } finally {
            recordRequestLog(order, channel, PayRequestLog.Action.QUERY, logger, start,
                    success, failedReason, context.getOperator());
        }

        // 本地已关闭但渠道已支付：关单请求失败 / 用户仍完成支付的典型场景，
        // 查单是漏回调的兜底，必须标异常单交人工或自动退款，不能因为终态就静默回显
        if (order.getStatus() == PayOrder.Status.CLOSED && result.getStatus() == PayOrder.Status.SUCCESS) {
            log.error("支付单已关闭但渠道已支付，需人工或自动退款: scene=主动查单, payNo={}, channelOrderNo={}, amount={}",
                    order.getPayNo(), result.getChannelOrderNo(), result.getPaidAmount());
            // 已关闭才允许打异常位：期间若已被补单成功，CAS 不生效，异常位不会误打
            PayOrderDTO abnormal = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                    .order(PayOrder.builder()
                            .id(order.getId())
                            .channelOrderNo(result.getChannelOrderNo())
                            .build())
                    .allowedFrom(EnumSet.of(PayOrder.Status.CLOSED))
                    .enableFeatures(EnumSet.of(PayOrder.Feature.ABNORMAL))
                    .scene("主动查单")
                    .operator(context.getOperator())
                    .build()).getOrder();
            if (!abnormal.getFeatures().contains(PayOrder.Feature.ABNORMAL)) {
                log.warn("支付单状态已变化，异常标记跳过: payNo={}, actual={}", order.getPayNo(), abnormal.getStatus());
            }
            return ProcessResult.success(abnormal);
        }
        // 本地已终态时只回显渠道状态，不做状态覆盖
        if (order.getStatus().isFinal() || result.getStatus() == null
                || result.getStatus() == order.getStatus()) {
            return ProcessResult.success(order);
        }
        // INIT / PAYING 等非终态：渠道尚未支付完成，保持本地状态
        PayOrder.Status target = result.getStatus();
        if (target != PayOrder.Status.SUCCESS && target != PayOrder.Status.CLOSED
                && target != PayOrder.Status.FAILED && target != PayOrder.Status.USER_PAYING) {
            return ProcessResult.success(order);
        }
        // 成功回填实付金额与支付时间；其余状态只推进状态与渠道交易号
        boolean paid = target == PayOrder.Status.SUCCESS;
        PayOrderDTO updated = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                .order(PayOrder.builder()
                        .id(order.getId())
                        .status(target)
                        .channelOrderNo(Optional.ofNullable(result.getChannelOrderNo()).orElse(order.getChannelOrderNo()))
                        .paidAmount(paid ? Optional.ofNullable(result.getPaidAmount()).orElse(order.getAmount()) : null)
                        .payTime(paid ? Optional.ofNullable(result.getPayTime()).orElse(LocalDateTime.now()) : null)
                        .build())
                .allowedFrom(target.getPrev())
                .scene("主动查单")
                .operator(context.getOperator())
                .build()).getOrder();
        return ProcessResult.success(updated);
    }
}
