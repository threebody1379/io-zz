package io.zz.ecs.pay.processor.impl.pay;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.dao.PayOrderMapper;
import io.zz.ecs.pay.dao.PayRefundMapper;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.processor.AbstractPayOrderProcessor;
import io.zz.ecs.pay.service.PayBeanConverter;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.service.PayRefundQueryService;
import io.zz.ecs.pay.service.PayRefundQueryService.PayRefundDTO;
import io.zz.ecs.pay.service.PayRefundService;
import io.zz.ecs.pay.service.PayRequestLogService;
import io.zz.ecs.pay.support.PayRequestLogger;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 执行退款：对已发起的退款单（INIT / FAILED）向渠道发起出款，成功后回写支付单已退金额与状态。
 * <p>
 * 退款单必须挂在当前支付单下（防止跨单退款）；渠道拒绝或异常都按退款失败落库并返回，
 * 不抛错阻塞调用方，便于对账后再次执行。
 * <p>
 * 本处理器是唯一保留「事务内调渠道」的动作：出款前用 for update 串行化额度校验与状态推进，
 * 行锁 / 当前读必须活到回写完成才能防住同一退款单重复出款。彻底拆开需要先引入
 * REFUNDING 在途占位 + 悬挂退款单对账补偿，否则渠道已出款而本地回写失败会无人收敛。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefundExecuteProcessor extends AbstractPayOrderProcessor {
    private final PayRefundQueryService payRefundQueryService;
    private final PayRefundService payRefundService;
    private final PayOrderService payOrderService;
    private final PayOrderMapper payOrderMapper;
    private final PayRefundMapper payRefundMapper;
    private final PayBeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Zssert.checkStringNotEmpty(param.getRefundNo(), "退款单号不能为空");

        // 执行退款以退款单定位：退款单校验与支付单加载都由本处理器完成（入口不预加载支付单）
        PayRefundDTO refund = payRefundQueryService.list(PayRefundQueryService.ListReq.builder()
                        .refundNo(param.getRefundNo())
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("退款单不存在"));
        PayOrderDTO order = requireOrder(refund.getPayOrderId(), null);

        PayRefundDTO applied = execute(refund, context.getOperator());

        // 退款成功会刷新支付单已退金额与状态，这里回读最新值
        PayOrderDTO refreshed = requireOrder(order.getId(), null);
        log.info("支付单执行退款: payNo={}, refundNo={}, status={}",
                order.getPayNo(), applied.getRefundNo(), applied.getStatus());
        return ProcessResult.success(refreshed, Map.of("refund", applied));
    }

    /**
     * 渠道退款：状态校验 -> 锁支付单复核额度 -> 调渠道 -> 回写退款单与支付单已退金额。
     */
    private PayRefundDTO execute(PayRefundDTO refund, WebOperator operator) {
        Zssert.check(isExecutable(refund.getStatus()), ResultCode.INVALID_PARAMS,
                "退款单[%s]当前状态[%s]不能发起退款", refund.getRefundNo(), refund.getStatus().getDesc());

        // 出款前加锁校验额度：建单之后订单可能又发生过退款，必须在真正调渠道前再确认一次。
        // for update 行锁把同一支付单的并发退款串行化，避免两笔同时通过额度校验。
        PayOrder locked = payOrderMapper.selectOne(Wrappers.<PayOrder>query()
                .eq("id", refund.getPayOrderId())
                .last("for update"));
        Zssert.checkNonNull(locked, ResultCode.ENTITY_NOT_FOUND, "支付订单不存在");
        PayOrderDTO order = beanConverter.fromPayOrder(locked);
        Zssert.check(order.getStatus().isPaid(), ResultCode.INVALID_PARAMS,
                "支付订单[%s]当前状态[%s]不可退款", order.getPayNo(), order.getStatus().getDesc());
        // 已退金额只算成功的退款，在途退款（INIT / REFUNDING）单独占额度；排除自身，避免与自己打架
        BigDecimal inFlight = payRefundMapper.selectList(Wrappers.<PayRefund>lambdaQuery()
                        .select(PayRefund::getRefundAmount)
                        .eq(PayRefund::getPayOrderId, locked.getId())
                        .ne(PayRefund::getId, refund.getId())
                        .in(PayRefund::getStatus, PayRefund.Status.INIT, PayRefund.Status.REFUNDING))
                .stream()
                .map(PayRefund::getRefundAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal refundable = order.getAmount()
                .subtract(Optional.ofNullable(order.getRefundAmount()).orElse(BigDecimal.ZERO))
                .subtract(inFlight);
        Zssert.check(refund.getRefundAmount().compareTo(refundable) <= 0, ResultCode.INVALID_PARAMS,
                "退款金额[%s]超过可退金额[%s]", refund.getRefundAmount(), refundable);

        // 拿到支付单行锁后重读退款单：事件重复投递 / 手动重试 / 渠道通知都可能已把它推进到终态，
        // 此时必须放弃本次出款，避免同一退款单在渠道被退两次。
        // 必须走「当前读」（for update）而不是普通查询：MySQL 默认 RR 隔离级别下普通 select 是一致性
        // 快照读，读到的是本事务首次读取时的快照，看不到其它已提交事务把该退款单推进到终态，
        // 快照读会让下面这道状态校验形同虚设（并发重复出款）。
        // 加锁顺序全模块固定为 pay_order -> pay_refund，不存在反向加锁，不会死锁。
        PayRefund lockedRefund = payRefundMapper.selectOne(Wrappers.<PayRefund>lambdaQuery()
                .eq(PayRefund::getId, refund.getId())
                .last("for update"));
        Zssert.checkNonNull(lockedRefund, ResultCode.ENTITY_NOT_FOUND, "退款单不存在");
        refund = beanConverter.fromPayRefund(lockedRefund);
        Zssert.check(isExecutable(refund.getStatus()), ResultCode.INVALID_PARAMS,
                "退款单[%s]当前状态[%s]不能发起退款", refund.getRefundNo(), refund.getStatus().getDesc());

        // 退款是在途单据的收尾动作：即便渠道已被禁用也必须能退，故不校验启用状态
        PayChannelService.PayChannelVO channelVO = payChannelService.getProcessorByCode(refund.getChannelCode());
        PayChannelService.PayChannelDTO channel = channelVO.getChannel();
        PayChannelProcessor processor = channelVO.getProcessor();

        // 渠道退款 + 请求日志：无论成功失败都要留痕（日志独立事务，业务回滚不影响）
        PayRequestLogger logger = new PayRequestLogger();
        long start = System.currentTimeMillis();
        String channelRefundNo;
        String failedReason = null;
        PayRefund.Status newStatus;
        try {
            PayChannelProcessor.RefundResult result = processor.refund(refund, order, channel, logger);
            channelRefundNo = Optional.ofNullable(result.getChannelRefundNo()).orElse("");
            if (Boolean.TRUE.equals(result.getAccepted())) {
                newStatus = PayRefund.Status.SUCCESS;
            } else {
                newStatus = PayRefund.Status.FAILED;
                failedReason = result.getMessage();
                log.warn("渠道退款被拒绝: refundNo={}, message={}", refund.getRefundNo(), result.getMessage());
            }
        } catch (Exception e) {
            // 渠道异常按退款失败落库，便于对账后重试
            log.warn("渠道退款异常: refundNo={}", refund.getRefundNo(), e);
            channelRefundNo = "";
            failedReason = Optional.ofNullable(e.getMessage()).orElse(e.getClass().getSimpleName());
            newStatus = PayRefund.Status.FAILED;
        }
        recordRequestLog(refund, channel, channelRefundNo, logger, start,
                newStatus, failedReason, operator);

        PayRefundDTO applied = payRefundService.upsert(PayRefundService.UpsertReq.builder()
                .refund(PayRefund.builder()
                        .id(refund.getId())
                        .status(newStatus)
                        .channelRefundNo(channelRefundNo)
                        .refundTime(newStatus.isSuccess() ? LocalDateTime.now() : null)
                        .build())
                .operator(operator)
                .build()).getRefund();
        if (applied.getStatus().isSuccess()) {
            // 退款成功后刷新支付单已退金额与状态（内部状态收敛，不是外部动作）
            payOrderService.refreshRefundInfo(applied.getPayOrderId());
        }
        return applied;
    }

    /**
     * 只有待退款 / 退款失败的单据可以出款：成功与终态单据重复执行会二次出款。
     */
    private boolean isExecutable(PayRefund.Status status) {
        return status == PayRefund.Status.INIT || status == PayRefund.Status.FAILED;
    }

    /**
     * 记录「我方请求渠道」的退款日志：适配器负责填充 path / request / response，
     * 这里统一补耗时与结果。日志使用独立事务，业务回滚不会丢日志。
     */
    private void recordRequestLog(PayRefundDTO refund, PayChannelService.PayChannelDTO channel,
                                  String channelRefundNo, PayRequestLogger logger, long startMillis,
                                  PayRefund.Status status, String failedReason, WebOperator operator) {
        try {
            payRequestLogService.record(PayRequestLogService.RecordReq.builder()
                    .direction(PayRequestLog.Direction.REQUEST)
                    .action(PayRequestLog.Action.REFUND)
                    .channelCode(channel.getCode())
                    .refType(PayRequestLog.RefType.REFUND)
                    .refNo(refund.getRefundNo())
                    .bizNo(refund.getBizNo())
                    .channelOrderNo(channelRefundNo)
                    .path(logger.getPath())
                    .httpMethod("POST")
                    .request(logger.getRequest())
                    .response(logger.getResponse())
                    .timeCost(System.currentTimeMillis() - startMillis)
                    .status(status.isSuccess() ? PayRequestLog.Status.SUCCESS : PayRequestLog.Status.FAILED)
                    .failedReason(failedReason)
                    .operator(operator)
                    .build());
        } catch (Exception e) {
            log.warn("支付渠道退款日志记录失败: refundNo={}", refund.getRefundNo(), e);
        }
    }

    /**
     * 本动作参数（REFUND_EXECUTE）。
     */
    @Data
    public static class Param {
        /** 退款单号：执行 / 重试这张退款单（由其反查支付单） */
        private String refundNo;
    }
}
