package io.zz.ecs.pay.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.dao.PayRefundMapper;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.event.inner.PayEventCode;
import io.zz.ecs.pay.event.inner.payload.PayRefundSucceededPayload;
import io.zz.ecs.pay.event.inner.payload.PayRefundUpsertedPayload;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.service.PayRefundQueryService;
import io.zz.ecs.pay.service.PayRefundQueryService.PayRefundDTO;
import io.zz.ecs.pay.service.PayRefundService;
import io.zz.ecs.pay.service.PayRequestLogService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 支付退款单：只负责建单落库（upsert，内部动作调用）与渠道退款通知（callback）；
 * 发起退款（建单）与执行退款（渠道出款、可重试）统一由支付单动作
 * {@code PayOrderProcessor.Action.REFUND} / {@code REFUND_EXECUTE} 驱动。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayRefundServiceImpl extends ServiceImpl<PayRefundMapper, PayRefund> implements PayRefundService {

    private final EventProducer eventProducer;
    private final PayRefundQueryService payRefundQueryService;
    private final PayOrderQueryService payOrderQueryService;
    private final PayChannelService payChannelService;
    private final PayRequestLogService payRequestLogService;
    private final PayOrderService payOrderService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        PayRefund refund = req.getRefund();
        Zssert.checkNonNull(refund, "退款单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        PayRefundDTO exist = Optional.ofNullable(refund.getId())
                .map(e -> payRefundQueryService.list(PayRefundQueryService.ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);
        Zssert.check(refund.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "退款单不存在");

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(PayRefund::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            refund.setFeature(feature);
        }

        boolean isChanged;
        if (refund.getId() == null) {
            Zssert.isTrue(refund.getPayOrderId() != null || StringUtils.hasText(refund.getPayNo()),
                    "支付订单ID与支付单号不能同时为空");
            Zssert.checkNonNull(refund.getRefundAmount(), "退款金额不能为空");
            Zssert.isTrue(refund.getRefundAmount().signum() > 0, "退款金额必须大于0");

            // 建单只做快照回填：额度校验（含在途占用）统一在真正出款时加行锁完成，
            // 见 RefundExecuteProcessor#execute，避免建单阶段持有支付单行锁
            PayOrderDTO order = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                            .id(refund.getPayOrderId())
                            .payNo(StringUtils.hasText(refund.getPayNo()) ? refund.getPayNo() : null)
                            .build())
                    .stream().findFirst()
                    .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("支付订单不存在"));

            // 退款建单幂等：同一支付单 + 同一业务退款单号只允许存在一笔有效退款单。
            // 重复提交 / 消息重投若各自开单，执行时会变成两笔真实出款，必须在这里收敛：
            // 已退款成功 / 已关闭 -> 拒绝；其余状态（INIT / REFUNDING / FAILED）复用原退款单继续处理
            if (StringUtils.hasText(refund.getBizNo())) {
                PayRefundDTO dup = payRefundQueryService.list(PayRefundQueryService.ListReq.builder()
                                .payOrderId(order.getId())
                                .bizNo(refund.getBizNo())
                                .build())
                        .stream().findFirst()
                        .orElse(null);
                if (dup != null) {
                    if (dup.getStatus() == PayRefund.Status.SUCCESS
                            || dup.getStatus() == PayRefund.Status.CLOSED) {
                        throw ResultCode.INVALID_PARAMS.toException(
                                "业务退款单[%s]当前状态[%s]，不允许重复申请",
                                refund.getBizNo(), dup.getStatus().getDesc());
                    }
                    log.info("业务退款单已存在，复用: payNo={}, bizNo={}, refundNo={}, status={}",
                            order.getPayNo(), refund.getBizNo(), dup.getRefundNo(), dup.getStatus());
                    return UpsertDTO.builder()
                            .refund(dup)
                            .build();
                }
            }

            // 发起退款不传 refundNo，必须用 ofNullable：Optional.of(null) 会抛无消息 NPE
            refund.setRefundNo(Optional.ofNullable(refund.getRefundNo()).filter(StringUtils::hasText)
                    .orElseGet(() -> PayRefund.REFUND_NO_PREFIX + IdWorker.getIdStr()));
            refund.setPayOrderId(order.getId());
            refund.setPayNo(order.getPayNo());
            refund.setBizType(Optional.ofNullable(refund.getBizType()).orElse(order.getBizType()));
            refund.setBizNo(Optional.ofNullable(refund.getBizNo()).orElse(""));
            refund.setChannelCode(order.getChannelCode());
            refund.setMemberId(Optional.ofNullable(refund.getMemberId()).orElse(order.getMemberId()));
            refund.setOrderAmount(order.getAmount());
            refund.setStatus(PayRefund.Status.INIT);
            refund.setChannelRefundNo("");
            refund.setCreator(req.getOperator().getOperatorName());
            refund.setCreatorId(req.getOperator().getOperatorId());
            refund.setModifier(req.getOperator().getOperatorName());
            refund.setModifierId(req.getOperator().getOperatorId());
            if (refund.getOrgId() == null) {
                refund.setOrgId(Optional.ofNullable(order.getOrgId()).orElse(req.getOperator().getOperatorOrgId()));
                refund.setOrgName(Optional.ofNullable(order.getOrgName()).orElse(req.getOperator().getOperatorOrgName()));
            }
            isChanged = true;
            try {
                save(refund);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                // 并发重复建单被 biz_unique_key 唯一键兜住：回查同一支付单下的业务退款单复用
                log.info("退款单并发建单冲突，回查复用: payNo={}, bizNo={}",
                        order.getPayNo(), refund.getBizNo());
                PayRefundDTO concurrent = payRefundQueryService.list(PayRefundQueryService.ListReq.builder()
                                .payOrderId(order.getId())
                                .bizNo(refund.getBizNo())
                                .build())
                        .stream().findFirst()
                        .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("退款单创建冲突，请重试"));
                return UpsertDTO.builder().refund(concurrent).build();
            }
        } else {
            // 退款单更新统一走这里：描述类字段（reason/callbackUrl/remark/feature）与动作字段
            // （status/channelRefundNo/refundTime）都通过同一个 updating 落库，并由下方统一广播 UPSERTED 事件。
            // 未设置的字段不会被覆盖（updateById 仅更新非空字段）。
            PayRefund updating = PayRefund.builder()
                    .id(exist.getId())
                    .reason(refund.getReason())
                    .callbackUrl(refund.getCallbackUrl())
                    .remark(refund.getRemark())
                    .feature(refund.getFeature())
                    .status(refund.getStatus())
                    .channelRefundNo(refund.getChannelRefundNo())
                    .refundTime(refund.getRefundTime())
                    .build();
            // 状态机：成功 / 关闭是终态，不允许回退或二次推进；FAILED 允许重试出款。
            // 重复回调 / 并发重试都可能基于同一旧状态通过校验，故再落一道 DB 级 CAS
            if (refund.getStatus() != null && refund.getStatus() != exist.getStatus()) {
                Zssert.check(exist.getStatus() != PayRefund.Status.SUCCESS
                                && exist.getStatus() != PayRefund.Status.CLOSED,
                        ResultCode.INVALID_PARAMS, "退款单[%s]已终态[%s]，不能变更",
                        exist.getRefundNo(), exist.getStatus().getDesc());
                Zssert.check(lambdaUpdate()
                                .eq(PayRefund::getId, exist.getId())
                                .eq(PayRefund::getStatus, exist.getStatus())
                                .set(PayRefund::getStatus, refund.getStatus())
                                .update(),
                        ResultCode.INVALID_PARAMS, "退款单[%s]状态已被并发推进，请刷新后重试",
                        exist.getRefundNo());
            }
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(updating, "id");
            updating.setModifier(req.getOperator().getOperatorName());
            updating.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(updating);
        }

        PayRefundDTO upserted = payRefundQueryService.list(PayRefundQueryService.ListReq.builder()
                        .id(refund.getId())
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("退款单不存在"));
        if (isChanged) {
            eventProducer.send(PayEventCode.PAY_REFUND_UPSERTED,
                    PayRefundUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        // 退款成功语义事件：状态首次推进到 SUCCESS 时单独广播，供下游（订单退款回写）订阅
        if (exist != null && exist.getStatus() != PayRefund.Status.SUCCESS
                && upserted.getStatus() == PayRefund.Status.SUCCESS) {
            eventProducer.send(PayEventCode.PAY_REFUND_SUCCEEDED,
                    PayRefundSucceededPayload.builder().refund(upserted).build());
        }
        return UpsertDTO.builder()
                .refund(upserted)
                .build();
    }

    /**
     * 渠道异步退款通知：验签 + 幂等 + 状态流转 + 落通知日志，成功后刷新支付单已退金额。
     * <p>
     * 回调由渠道触发、不由调用者选择，因此不走支付单的 Action 分发；
     * 通知一律以系统身份落库（{@link WebOperator#SYS}）。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public PayRefundDTO callback(CallbackReq req) {
        Zssert.checkNonNull(req, "退款通知不能为空");
        Zssert.checkStringNotEmpty(req.getRefundNo(), "退款单号不能为空");
        Zssert.checkNonNull(req.getSuccess(), "退款结果不能为空");
        PayRefundDTO refund = payRefundQueryService.list(PayRefundQueryService.ListReq.builder()
                        .refundNo(req.getRefundNo())
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("退款单不存在"));

        PayChannelService.PayChannelVO channelVO = payChannelService.getProcessorByCode(
                Optional.ofNullable(req.getChannelCode()).orElse(refund.getChannelCode()));
        PayChannelService.PayChannelDTO channel = channelVO.getChannel();
        Zssert.check(channel.getCode().equals(refund.getChannelCode()), ResultCode.INVALID_PARAMS,
                "通知渠道[%s]与退款单渠道[%s]不一致", channel.getCode(), refund.getChannelCode());

        // 验签必须早于任何判定：见 PayOrderServiceImpl#callback 同款顺序要求
        PayChannelProcessor processor = channelVO.getProcessor();
        if (!processor.verifyCallback(req.getHeaders(), req.getBody(), channel, req.getSign())) {
            recordCallbackLog(refund, channel, req, PayRequestLog.Status.FAILED, "通知验签失败");
            throw ResultCode.INVALID_PARAMS.toException("退款通知验签失败");
        }

        // 渠道通知幂等：同一渠道通知ID只处理一次，且必须确认退款单已落到通知期望的终态。
        // 只判「日志是否存在」会形成幽灵幂等（通知日志走独立事务，业务回滚后日志仍在），
        // 见 PayOrderServiceImpl#callback 的详细说明
        if (payRequestLogService.existsByLogNo(req.getChannelCallbackNo())
                && isCallbackApplied(refund, req)) {
            log.info("退款通知重复投递，已忽略: refundNo={}, channelCallbackNo={}, status={}",
                    refund.getRefundNo(), req.getChannelCallbackNo(), refund.getStatus());
            // 幂等命中时也要保证支付单已退金额已收敛：上次处理可能在刷新支付单前回滚了
            if (refund.getStatus().isSuccess()) {
                payOrderService.refreshRefundInfo(refund.getPayOrderId());
            }
            return refund;
        }

        if (refund.getStatus().isSuccess()) {
            recordCallbackLog(refund, channel, req, PayRequestLog.Status.IGNORED,
                    "退款单已成功，重复通知已忽略");
            return refund;
        }
        Zssert.check(!refund.getStatus().isFinal(), ResultCode.INVALID_PARAMS,
                "退款单[%s]已处于终态[%s]，不接受退款通知",
                refund.getRefundNo(), refund.getStatus().getDesc());

        BigDecimal refundAmount = Optional.ofNullable(req.getRefundAmount()).orElse(refund.getRefundAmount());
        Zssert.check(refundAmount.compareTo(refund.getRefundAmount()) == 0, ResultCode.INVALID_PARAMS,
                "通知退款金额[%s]与退款单金额[%s]不一致", refundAmount, refund.getRefundAmount());

        boolean success = Boolean.TRUE.equals(req.getSuccess());
        PayRefundDTO updated = upsert(UpsertReq.builder()
                .refund(PayRefund.builder()
                        .id(refund.getId())
                        .status(success ? PayRefund.Status.SUCCESS : PayRefund.Status.FAILED)
                        .channelRefundNo(Optional.ofNullable(req.getChannelRefundNo())
                                .orElse(refund.getChannelRefundNo()))
                        .refundTime(success
                                ? Optional.ofNullable(req.getCallbackTime()).orElse(LocalDateTime.now())
                                : null)
                        .build())
                .operator(WebOperator.SYS)
                .build()).getRefund();

        recordCallbackLog(refund, channel, req, PayRequestLog.Status.SUCCESS,
                success ? "退款成功" : "渠道通知退款失败");

        if (updated.getStatus().isSuccess()) {
            payOrderService.refreshRefundInfo(updated.getPayOrderId());
        }
        return updated;
    }

    /**
     * 该渠道通知的期望结果是否已经落到退款单上（幂等判定的依据，理由同支付单侧）。
     */
    private boolean isCallbackApplied(PayRefundDTO refund, CallbackReq req) {
        return Boolean.TRUE.equals(req.getSuccess())
                ? refund.getStatus() == PayRefund.Status.SUCCESS
                : refund.getStatus() == PayRefund.Status.FAILED;
    }

    /**
     * 记录「渠道通知我方」的退款日志：验签失败 / 重复通知 / 正常结果都留痕。
     * <p>
     * 日志使用独立事务，业务回滚不会丢日志；记日志失败也不能影响通知处理结果。
     */
    private void recordCallbackLog(PayRefundDTO refund, PayChannelService.PayChannelDTO channel,
                                   CallbackReq req, PayRequestLog.Status status, String message) {
        Map<String, Object> headers = req.getHeaders() == null ? null : new LinkedHashMap<>(req.getHeaders());
        try {
            payRequestLogService.record(PayRequestLogService.RecordReq.builder()
                    .direction(PayRequestLog.Direction.CALLBACK)
                    .action(PayRequestLog.Action.REFUND_CALLBACK)
                    .channelCode(channel.getCode())
                    .refType(PayRequestLog.RefType.REFUND)
                    .refNo(refund.getRefundNo())
                    .bizNo(refund.getBizNo())
                    .channelOrderNo(req.getChannelRefundNo())
                    .httpMethod(Optional.ofNullable(req.getHttpMethod()).orElse("POST"))
                    .status(status)
                    .failedReason(message)
                    .logNo(req.getChannelCallbackNo())
                    .headers(headers)
                    // CALLBACK 方向：渠道通知原文统一放 request
                    .request(req.getBody())
                    .sourceIp(req.getSourceIp())
                    .logTime(Optional.ofNullable(req.getCallbackTime()).orElse(LocalDateTime.now()))
                    .operator(WebOperator.SYS)
                    .build());
        } catch (Exception e) {
            log.warn("退款通知日志记录失败: refundNo={}", refund.getRefundNo(), e);
        }
    }
}
