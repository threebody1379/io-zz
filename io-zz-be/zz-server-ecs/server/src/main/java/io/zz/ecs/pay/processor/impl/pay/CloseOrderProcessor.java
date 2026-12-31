package io.zz.ecs.pay.processor.impl.pay;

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
 * 关单：关闭未支付的支付单。
 * <p>
 * 渠道关单失败只告警：本地单据仍按关单处理，避免渠道抖动导致无法关单；
 * USER_PAYING 单据渠道可能已扣款，必须先查单确认或撤销，不能直接关闭。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CloseOrderProcessor extends AbstractPayOrderProcessor {
    private final PayOrderService payOrderService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        PayOrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);

        Zssert.check(!order.getStatus().isFinal(), ResultCode.INVALID_PARAMS,
                "支付订单[%s]已处于终态[%s]，不能关闭", order.getPayNo(), order.getStatus().getDesc());
        // 用户支付中：渠道可能已扣款，必须先查单确认或撤销，不能直接关单
        Zssert.check(!order.getStatus().isWaitConfirm(), ResultCode.INVALID_PARAMS,
                "支付订单[%s]用户支付中，请先查单确认或撤销", order.getPayNo());

        // 渠道关单失败只告警：本地单据仍按关单处理，避免渠道抖动导致无法关单
        PayChannelService.PayChannelDTO channel = null;
        PayRequestLogger logger = new PayRequestLogger();
        long start = System.currentTimeMillis();
        boolean success = false;
        String failedReason = null;
        try {
            PayChannelService.PayChannelVO channelVO = requireChannel(order.getChannelCode());
            channel = channelVO.getChannel();
            channelVO.getProcessor().close(order, channel, logger);
            success = true;
        } catch (Exception e) {
            failedReason = Optional.ofNullable(e.getMessage()).orElse(e.getClass().getSimpleName());
            log.warn("渠道关单失败，按本地关单处理: payNo={}", order.getPayNo(), e);
        } finally {
            if (channel != null) {
                recordRequestLog(order, channel, PayRequestLog.Action.CLOSE, logger, start,
                        success, failedReason, context.getOperator());
            }
        }

        // 关单只允许从 INIT / PAYING 推进：若校验后并发进入了 USER_PAYING / SUCCESS，CAS 拒绝并报错
        PayOrderDTO updated = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                .order(PayOrder.builder()
                        .id(order.getId())
                        .status(PayOrder.Status.CLOSED)
                        .remark(param.getRemark())
                        .build())
                .allowedFrom(PayOrder.Status.closeAllowedFrom())
                .scene("关单")
                .operator(context.getOperator())
                .build()).getOrder();
        // CAS 没落到 CLOSED：校验后并发进入了 USER_PAYING / SUCCESS，渠道可能已扣款，不能静默成功
        Zssert.check(updated.getStatus() == PayOrder.Status.CLOSED, ResultCode.INVALID_PARAMS,
                "支付订单[%s]当前状态[%s]，并发操作已推进状态，本次关单未生效，请刷新后重试",
                updated.getPayNo(), updated.getStatus().getDesc());
        return ProcessResult.success(updated);
    }

    /**
     * 本动作参数（CLOSE）。
     */
    @Data
    public static class Param {
        /** 关单备注 */
        private String remark;
    }
}
