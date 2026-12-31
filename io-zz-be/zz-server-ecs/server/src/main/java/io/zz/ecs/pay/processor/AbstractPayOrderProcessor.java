package io.zz.ecs.pay.processor;

import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayRequestLogService;
import io.zz.ecs.pay.support.PayRequestLogger;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;

import java.util.Optional;

/**
 * 支付单动作处理器基类：统一支付单 / 渠道加载口径与渠道请求日志落库。
 * <p>
 * 子类只写自己的动作逻辑。公共能力用字段注入提供，避免每个子类的构造器都要重复声明这些依赖；
 * 这里<b>不写支付单</b>——建单、状态流转、字段更新一律走 {@code PayOrderService#upsert}。
 */
@Slf4j
public abstract class AbstractPayOrderProcessor implements PayOrderProcessor {

    @Autowired
    protected PayOrderQueryService payOrderQueryService;

    @Autowired
    protected PayChannelService payChannelService;

    @Autowired
    protected PayRequestLogService payRequestLogService;

    /**
     * 按 ID 或支付单号加载支付单（不存在直接抛业务异常）。
     */
    protected PayOrderDTO requireOrder(Long id, String payNo) {
        Zssert.isTrue(id != null || StringUtils.hasText(payNo), "支付订单ID与支付单号不能同时为空");
        return payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                .id(id)
                .payNo(StringUtils.hasText(payNo) ? payNo : null)
                .build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("支付订单不存在"));
    }

    /**
     * 按渠道编码取渠道配置与适配器，<b>不校验启用状态</b>：在途单据收尾（查单 / 关单 / 撤销）必须可用。
     */
    protected PayChannelService.PayChannelVO requireChannel(String channelCode) {
        return payChannelService.getProcessorByCode(channelCode);
    }

    /**
     * 按渠道编码取渠道配置与适配器，并校验启用状态（新发起的下单 / 付款码支付入口使用）。
     */
    protected PayChannelService.PayChannelVO requireEnabledChannel(String channelCode) {
        PayChannelService.PayChannelVO channelVO = requireChannel(channelCode);
        Zssert.check(channelVO.getChannel().getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS,
                "支付渠道[%s]已禁用", channelVO.getChannel().getCode());
        return channelVO;
    }

    /**
     * 记录「我方请求渠道」的日志（下单 / 查单 / 付款码 / 关单 / 撤销）：适配器负责填充 path / request / response，
     * 这里统一补耗时与结果。日志使用独立事务，业务回滚不会丢日志。
     */
    protected void recordRequestLog(PayOrderDTO order, PayChannelService.PayChannelDTO channel,
                                    PayRequestLog.Action action, PayRequestLogger logger,
                                    long startMillis, boolean success, String failedReason, WebOperator operator) {
        try {
            payRequestLogService.record(PayRequestLogService.RecordReq.builder()
                    .direction(PayRequestLog.Direction.REQUEST)
                    .action(action)
                    .channelCode(channel.getCode())
                    .refType(PayRequestLog.RefType.PAY)
                    .refNo(order.getPayNo())
                    .bizNo(order.getBizNo())
                    .channelOrderNo(order.getChannelOrderNo())
                    .path(logger.getPath())
                    .httpMethod(Optional.ofNullable(logger.getMethod()).orElse("POST"))
                    .request(logger.getRequest())
                    .response(logger.getResponse())
                    .timeCost(System.currentTimeMillis() - startMillis)
                    .status(success ? PayRequestLog.Status.SUCCESS : PayRequestLog.Status.FAILED)
                    .failedReason(failedReason)
                    .sourceIp(order.getClientIp())
                    .operator(operator)
                    .build());
        } catch (Exception e) {
            log.warn("支付渠道请求日志记录失败: payNo={}, action={}", order.getPayNo(), action, e);
        }
    }
}
