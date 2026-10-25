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

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 付款码支付（被扫）：商户扫用户付款码后同步扣款，按渠道返回的归一化状态落库。
 * <p>
 * 付款码只在内存与渠道报文之间流转：不写单据字段、不写请求日志明文。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MicropayProcessor extends AbstractPayOrderProcessor {
    private final PayOrderService payOrderService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        PayOrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);
        Zssert.checkStringNotEmpty(param.getAuthCode(), "用户付款码不能为空");

        // 收银员重复提交同一付款码：已支付直接幂等回显
        if (order.getStatus().isPaid()) {
            return ProcessResult.success(order);
        }
        // 用户输密中再次提交付款码存在重复扣款风险，必须先查单确认
        Zssert.check(!order.getStatus().isWaitConfirm(), ResultCode.INVALID_PARAMS,
                "支付订单[%s]用户支付中，请先查单确认", order.getPayNo());
        Zssert.check(order.getStatus() == PayOrder.Status.INIT || order.getStatus() == PayOrder.Status.PAYING,
                ResultCode.INVALID_PARAMS, "支付订单[%s]当前状态[%s]不能发起付款码支付",
                order.getPayNo(), order.getStatus().getDesc());
        Zssert.check(order.getExpireTime() == null || order.getExpireTime().isAfter(LocalDateTime.now()),
                ResultCode.INVALID_PARAMS, "支付订单[%s]已过期，请重新建单", order.getPayNo());

        // 发起支付必须校验启用状态（按编码查询不校验）
        PayChannelService.PayChannelVO channelVO = requireEnabledChannel(order.getChannelCode());
        PayChannelService.PayChannelDTO channel = channelVO.getChannel();
        Zssert.check(channel.getScene() == PayChannel.Scene.MICRO_PAY, ResultCode.INVALID_PARAMS,
                "渠道[%s]不是被扫场景，不能发起付款码支付", channel.getCode());
        PayChannelProcessor processor = channelVO.getProcessor();

        PayRequestLogger logger = new PayRequestLogger();
        long start = System.currentTimeMillis();
        PayChannelProcessor.QueryResult result;
        boolean success = false;
        String failedReason = null;
        try {
            result = processor.micropay(order, channel, param.getAuthCode(), logger);
            success = true;
        } catch (Exception e) {
            failedReason = Optional.ofNullable(e.getMessage()).orElse(e.getClass().getSimpleName());
            throw e;
        } finally {
            // 兜底脱敏：适配器漏脱敏时，付款码也不允许随日志落库
            logger.mask(param.getAuthCode());
            recordRequestLog(order, channel, PayRequestLog.Action.MICRO_PAY, logger, start,
                    success, failedReason, context.getOperator());
        }

        PayOrder.Status channelStatus = Optional.ofNullable(result.getStatus())
                .orElse(PayOrder.Status.PAYING);
        PayOrder.Status newStatus = switch (channelStatus) {
            case SUCCESS, USER_PAYING, FAILED, CLOSED -> channelStatus;
            // 渠道结果不明确（INIT / PAYING）：保持支付中，等查单或异步通知确认
            default -> PayOrder.Status.PAYING;
        };
        boolean paid = newStatus == PayOrder.Status.SUCCESS;
        String channelOrderNo = Optional.ofNullable(result.getChannelOrderNo()).orElse("");

        PayOrderDTO updated = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                .order(PayOrder.builder()
                        .id(order.getId())
                        .status(newStatus)
                        .paidAmount(paid ? Optional.ofNullable(result.getPaidAmount()).orElse(order.getAmount()) : null)
                        .payTime(paid ? Optional.ofNullable(result.getPayTime()).orElse(LocalDateTime.now()) : null)
                        .channelOrderNo(channelOrderNo)
                        .clientIp(param.getClientIp())
                        .build())
                .allowedFrom(newStatus.getPrev())
                .scene("付款码支付")
                .operator(context.getOperator())
                .build()).getOrder();
        log.info("付款码支付: payNo={}, status={}, message={}",
                order.getPayNo(), newStatus, result.getMessage());
        return ProcessResult.success(updated);
    }

    /**
     * 本动作参数（MICROPAY）。
     */
    @Data
    public static class Param {
        /** 用户付款码：仅内存传递，禁止落库、禁止写入请求日志明文 */
        private String authCode;
        /** 发起付款码支付的客户端IP */
        private String clientIp;
    }
}
