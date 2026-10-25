package io.zz.ecs.pay.processor.impl.pay;

import io.zz.ecs.pay.channel.PayChannelProcessor;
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

import java.util.Optional;

/**
 * 撤销：作废渠道侧「用户支付中」的单据，撤销成功后本地置为 CLOSED。
 * <p>
 * 撤销失败直接抛出：渠道可能已扣款，此时不允许关单，调用方应先查单确认，
 * 否则会出现「本地已关闭、渠道已收款」的账实不符。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReverseOrderProcessor extends AbstractPayOrderProcessor {
    private final PayOrderService payOrderService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        PayOrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);

        // 已收款只能退款，撤销针对的是「未完成的扣款」
        Zssert.check(!order.getStatus().isPaid(), ResultCode.INVALID_PARAMS,
                "支付订单[%s]已支付，不能撤销，请走退款", order.getPayNo());
        Zssert.check(order.getStatus() == PayOrder.Status.USER_PAYING
                        || order.getStatus() == PayOrder.Status.PAYING,
                ResultCode.INVALID_PARAMS, "支付订单[%s]当前状态[%s]不能撤销",
                order.getPayNo(), order.getStatus().getDesc());

        PayChannelService.PayChannelVO channelVO = requireChannel(order.getChannelCode());
        PayChannelService.PayChannelDTO channel = channelVO.getChannel();
        PayChannelProcessor processor = channelVO.getProcessor();

        PayRequestLogger logger = new PayRequestLogger();
        long start = System.currentTimeMillis();
        boolean success = false;
        String failedReason = null;
        try {
            processor.reverse(order, channel, logger);
            success = true;
        } catch (Exception e) {
            failedReason = Optional.ofNullable(e.getMessage()).orElse(e.getClass().getSimpleName());
            throw e;
        } finally {
            recordRequestLog(order, channel, PayRequestLog.Action.REVERSE, logger, start,
                    success, failedReason, context.getOperator());
        }

        // 只允许从支付中 / 用户支付中收尾：渠道可能已扣款，CAS 被拒时直接报错让调用方先查单
        PayOrderDTO updated = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                .order(PayOrder.builder()
                        .id(order.getId())
                        .status(PayOrder.Status.CLOSED)
                        .remark(param.getRemark())
                        .build())
                .allowedFrom(PayOrder.Status.reverseAllowedFrom())
                .scene("撤销")
                .operator(context.getOperator())
                .build()).getOrder();
        // CAS 没落到 CLOSED：渠道可能已扣款，报错让调用方先查单确认
        Zssert.check(updated.getStatus() == PayOrder.Status.CLOSED, ResultCode.INVALID_PARAMS,
                "支付订单[%s]当前状态[%s]，并发操作已推进状态，本次撤销未生效，请刷新后重试",
                updated.getPayNo(), updated.getStatus().getDesc());
        return ProcessResult.success(updated);
    }

    /**
     * 本动作参数（REVERSE）。
     */
    @Data
    public static class Param {
        /** 撤销备注 */
        private String remark;
    }
}
