package io.zz.ecs.pay.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.merchant.dao.MerchantStoreMapper;
import io.zz.ecs.merchant.entity.MerchantStore;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.dao.PayOrderMapper;
import io.zz.ecs.pay.dao.PayRefundMapper;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.event.inner.PayEventCode;
import io.zz.ecs.pay.event.inner.payload.PayOrderUpsertedPayload;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.service.PayRequestLogService;
import io.zz.support.common.enums.Currency;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 支付订单：对外只有 process 一个写入口，按 {@link PayOrderProcessor.Action}
 * 分发到各动作处理器（建单 / 下单 / 付款码 / 查单 / 撤销 / 关单 / 发起退款 / 执行退款）——这些动作均由外部服务发起；
 * 支付单的唯一落库入口是 {@link #upsert}（建单 / 状态流转 / 字段更新，仅内部调用、Controller 不暴露）；
 * 渠道异步支付通知走 {@link #callback}，退款后刷新支付单走 {@link #refreshRefundInfo}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayOrderServiceImpl extends ServiceImpl<PayOrderMapper, PayOrder> implements PayOrderService {

    private final ApplicationContext applicationContext;
    private final EventProducer eventProducer;
    private final PayChannelService payChannelService;
    private final PayOrderQueryService payOrderQueryService;
    private final PayRequestLogService payRequestLogService;
    private final PayRefundMapper payRefundMapper;
    private final MerchantStoreMapper merchantStoreMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        PayOrder order = req.getOrder();
        Zssert.checkNonNull(order, "支付订单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于建单校验与事件 oldValue
        PayOrderDTO exist = Optional.ofNullable(order.getId())
                .map(e -> payOrderQueryService.list(PayOrderQueryService.ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);
        Zssert.check(order.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "支付订单不存在");

        boolean isChanged;
        if (order.getId() == null) {
            Zssert.checkStringNotEmpty(order.getBizType(), "业务类型不能为空");
            Zssert.checkStringNotEmpty(order.getBizNo(), "业务单号不能为空");
            Zssert.checkNonNull(order.getAmount(), "应付金额不能为空");
            Zssert.isTrue(order.getAmount().signum() > 0, "应付金额必须大于0");

            // 建单幂等：同一业务单据（bizType + bizNo）不允许随手重复开单
            //   存在待支付单据   -> 直接复用（重复提交 / 前端重试 / 消息重投）；
            //   已存在收款单据   -> 拒绝，避免同一业务单重复收款；
            //   只剩失败 / 已关闭 -> 属于重新支付，允许开出新单据。
            // 重新支付必须允许产生新单据，故唯一键只对「非终态单据」生效（active_biz_key 生成列），
            // 关单 / 失败后该列变 NULL 即可重新开单。并发撞键由下方 DuplicateKeyException 回查复用兜底，
            // 不再依赖 /pay/order/process 的分布式锁（内部调用会绕过它）
            List<PayOrderDTO> bizOrders = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                    .bizType(order.getBizType())
                    .bizNo(order.getBizNo())
                    .build());
            LocalDateTime now = LocalDateTime.now();
            Optional<PayOrderDTO> pending = bizOrders.stream()
                    // 非终态 = INIT / PAYING / USER_PAYING，才是「仍在等待付款」的单据
                    .filter(e -> !e.getStatus().isFinal())
                    // 已过期的待支付单不再复用：它本该被 PayOrderExpireJob 关闭，
                    // 复用会让用户扫一张渠道侧即将失效的单
                    .filter(e -> e.getExpireTime() == null || e.getExpireTime().isAfter(now))
                    .max(Comparator.comparing(PayOrderDTO::getId));
            if (pending.isPresent()) {
                log.info("业务单据已有待支付支付单，复用: bizType={}, bizNo={}, payNo={}, status={}",
                        order.getBizType(), order.getBizNo(),
                        pending.get().getPayNo(), pending.get().getStatus());
                return UpsertDTO.builder()
                        .order(pending.get())
                        .build();
            }
            // 组合支付（如部分现金 + 部分扫码）下同一业务单会先后开多张支付单，
            // 由业务方显式开启 allowRepeatedPay 并自行保证不超收
            if (bizOrders.stream().anyMatch(e -> e.getStatus().isPaid())
                    && !Boolean.TRUE.equals(req.getAllowRepeatedPay())) {
                throw ResultCode.INVALID_PARAMS.toException(
                        "业务单据[%s/%s]已完成支付，不允许重复开单", order.getBizType(), order.getBizNo());
            }

            // 建单时的特性位：单据尚不存在，直接在 0 上叠加 / 关闭
            if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                    || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
                Long feature = BitMask.enableBits(0L, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
                feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
                order.setFeature(feature);
            }

            // 线下收银台可只传 terminalNo：终端绑定的渠道（含 scene）决定该终端走主扫还是被扫
            PayChannelService.PayChannelDTO channel;
            if (StringUtils.hasText(order.getChannelCode())) {
                channel = payChannelService.getProcessorByCode(order.getChannelCode()).getChannel();
                // 按编码查询不校验启用状态，建单入口在此兜底
                Zssert.check(channel.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS,
                        "支付渠道[%s]已禁用", channel.getCode());
            } else {
                Zssert.checkStringNotEmpty(order.getTerminalNo(), "终端号不能为空");
                // 终端与渠道一一绑定（DB 唯一键），list 命中的启用渠道唯一
                channel = payChannelService.list(PayChannelService.ListReq.builder()
                                .terminalNo(order.getTerminalNo())
                                .status(EnableEnum.ENABLE)
                                .limitSize(1)
                                .build())
                        .stream().findFirst()
                        .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                                "终端[" + order.getTerminalNo() + "]未绑定启用中的支付渠道"));
            }
            // 渠道已绑定终端时，禁止跨终端使用（避免 A 终端的单据走 B 终端的渠道）
            if (StringUtils.hasText(order.getChannelCode()) && StringUtils.hasText(order.getTerminalNo())) {
                Zssert.check(!StringUtils.hasText(channel.getTerminalNo())
                                || channel.getTerminalNo().equals(order.getTerminalNo()),
                        ResultCode.INVALID_PARAMS, "终端[%s]与渠道[%s]绑定的终端[%s]不一致",
                        order.getTerminalNo(), channel.getCode(), channel.getTerminalNo());
            }
            // 建单入口不传 payNo，必须用 ofNullable：Optional.of(null) 会抛无消息 NPE
            order.setPayNo(Optional.ofNullable(order.getPayNo()).filter(StringUtils::hasText)
                    .orElseGet(() -> PayOrder.PAY_NO_PREFIX + IdWorker.getIdStr()));
            order.setChannelCode(channel.getCode());
            // 渠道场景快照：主扫即 NATIVE，决定 prepay 返回二维码还是唤起参数
            order.setPayScene(channel.getScene());
            // 线上默认为 ONLINE；门店与商户归属在建单时按档案归一，只落 ID、不存编码与名称快照
            order.setTradeScene(Optional.ofNullable(order.getTradeScene())
                    .orElse(PayOrder.TradeScene.ONLINE));
            if (order.getStoreId() != null && order.getStoreId() > 0) {
                MerchantStore store = merchantStoreMapper.selectById(order.getStoreId());
                Zssert.checkNonNull(store, ResultCode.ENTITY_NOT_FOUND, "门店不存在");
                Zssert.check(!Objects.equals(EnableEnum.DISABLE, store.getStatus()),
                        ResultCode.INVALID_PARAMS, "门店[{}]已停用", store.getName());
                // 以门店档案为准：归属商户 / 组织由门店带出，调用方传值不覆盖
                order.setMerchantId(store.getMerchantId());
                if (order.getOrgId() == null) {
                    order.setOrgId(store.getOrgId());
                    order.setOrgName(store.getOrgName());
                }
            }
            if (order.getTradeScene() == PayOrder.TradeScene.OFFLINE) {
                Zssert.check(order.getStoreId() != null && order.getStoreId() > 0,
                        ResultCode.INVALID_PARAMS, "线下支付必须关联门店（storeId）");
            }
            order.setPaidAmount(BigDecimal.ZERO);
            order.setRefundAmount(BigDecimal.ZERO);
            order.setCurrency(Optional.ofNullable(order.getCurrency()).orElse(Currency.CNY));
            order.setStatus(PayOrder.Status.INIT);
            order.setChannelOrderNo("");
            order.setExpireTime(Optional.ofNullable(order.getExpireTime())
                    .orElse(LocalDateTime.now().plusMinutes(30)));
            order.setCreator(req.getOperator().getOperatorName());
            order.setCreatorId(req.getOperator().getOperatorId());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            if (order.getOrgId() == null) {
                order.setOrgId(req.getOperator().getOperatorOrgId());
                order.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            try {
                save(order);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                // 并发重复建单被 active_biz_key 唯一键兜住：回查同一业务单仍在等待付款的单据复用
                log.info("支付单并发建单冲突，回查复用: bizType={}, bizNo={}",
                        order.getBizType(), order.getBizNo());
                PayOrderDTO concurrent = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                                .bizType(order.getBizType())
                                .bizNo(order.getBizNo())
                                .build())
                        .stream()
                        .filter(x -> !x.getStatus().isFinal())
                        .max(Comparator.comparing(PayOrderDTO::getId))
                        .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("支付单创建冲突，请重试"));
                return UpsertDTO.builder().order(concurrent).build();
            }
        } else {
            // 更新：状态流转带 CAS 前置状态，只写非空字段，未传的字段保持原值
            LambdaUpdateWrapper<PayOrder> wrapper = Wrappers.<PayOrder>lambdaUpdate()
                    .eq(PayOrder::getId, exist.getId());
            if (!CollectionUtils.isEmpty(req.getAllowedFrom())) {
                // 允许「已经是目标状态」的重入：同一条流转可重复执行（如支付中再次下单），
                // 其余情况必须仍在允许的来源状态内，否则说明状态已被并发推进
                wrapper.and(w -> w.in(PayOrder::getStatus, req.getAllowedFrom())
                        .or().eq(order.getStatus() != null, PayOrder::getStatus, order.getStatus()));
            }

            boolean hasContent = false;
            if (order.getStatus() != null) {
                wrapper.set(PayOrder::getStatus, order.getStatus());
                // 关闭态补关单时间：关单 / 撤销 / 渠道关闭通知都走这里，避免关闭单据缺失收尾时间
                if (order.getStatus() == PayOrder.Status.CLOSED) {
                    wrapper.set(PayOrder::getCloseTime, LocalDateTime.now());
                }
                hasContent = true;
            }
            if (order.getPaidAmount() != null) {
                wrapper.set(PayOrder::getPaidAmount, order.getPaidAmount());
                hasContent = true;
            }
            if (order.getRefundAmount() != null) {
                wrapper.set(PayOrder::getRefundAmount, order.getRefundAmount());
                hasContent = true;
            }
            if (order.getPayTime() != null) {
                wrapper.set(PayOrder::getPayTime, order.getPayTime());
                hasContent = true;
            }
            if (StringUtils.hasText(order.getChannelOrderNo())) {
                wrapper.set(PayOrder::getChannelOrderNo, order.getChannelOrderNo());
                hasContent = true;
            }
            if (StringUtils.hasText(order.getClientIp())) {
                wrapper.set(PayOrder::getClientIp, order.getClientIp());
                hasContent = true;
            }
            if (order.getSubject() != null) {
                wrapper.set(PayOrder::getSubject, order.getSubject());
                hasContent = true;
            }
            if (order.getBody() != null) {
                wrapper.set(PayOrder::getBody, order.getBody());
                hasContent = true;
            }
            if (order.getCallbackUrl() != null) {
                wrapper.set(PayOrder::getCallbackUrl, order.getCallbackUrl());
                hasContent = true;
            }
            if (order.getExpireTime() != null) {
                wrapper.set(PayOrder::getExpireTime, order.getExpireTime());
                hasContent = true;
            }
            if (order.getRemark() != null) {
                wrapper.set(PayOrder::getRemark, order.getRemark());
                hasContent = true;
            }
            // 特性位用 SQL 位运算：读-改-写会覆盖并发写入的其它特性位（如 RECONCILED）
            if (!CollectionUtils.isEmpty(req.getEnableFeatures())) {
                wrapper.setSql("feature = feature | " + BitMask.enableBits(0L, req.getEnableFeatures()));
                hasContent = true;
            }
            if (!CollectionUtils.isEmpty(req.getDisableFeatures())) {
                wrapper.setSql("feature = feature & ~" + BitMask.enableBits(0L, req.getDisableFeatures()));
                hasContent = true;
            }

            if (!hasContent) {
                isChanged = false;
            } else {
                wrapper.set(PayOrder::getModifier, req.getOperator().getOperatorName());
                if (req.getOperator().getOperatorId() != null) {
                    wrapper.set(PayOrder::getModifierId, req.getOperator().getOperatorId());
                }
                isChanged = update(wrapper);
                if (!isChanged && !CollectionUtils.isEmpty(req.getAllowedFrom())) {
                    log.warn("支付单更新未生效（状态已被并发推进）: payNo={}, allowedFrom={}",
                            exist.getPayNo(), req.getAllowedFrom());
                }
            }
        }

        PayOrderDTO upserted = requireOrder(order.getId(), null);
        if (isChanged) {
            PayOrderUpsertedPayload payload = PayOrderUpsertedPayload.builder()
                    .newValue(upserted)
                    .oldValue(exist)
                    .build();
            eventProducer.send(PayEventCode.PAY_ORDER_UPSERTED, payload);
            // 支付成功额外广播语义事件：下游（订单回写 / 消息通知 / 对账）各自注册独立事件码，
            // 避免多个业务争抢 UPSERTED 的唯一 handler
            if (upserted.getStatus() == PayOrder.Status.SUCCESS
                    && (exist == null || exist.getStatus() != PayOrder.Status.SUCCESS)) {
                eventProducer.send(PayEventCode.PAY_ORDER_PAID, payload);
            }
        }
        return UpsertDTO.builder()
                .order(upserted)
                .build();
    }

    /**
     * 动作统一入口：加载支付单后按 Action 取对应处理器，处理器共用同一个 ProcessContext。
     * <p>
     * 渠道交互是同步 HTTP（连接 5s / 请求 15s），不能包在数据库事务里：这里不开事务，
     * 处理器的写库动作由各自 upsert / record 的短事务提交，渠道请求日志仍走 REQUIRES_NEW 独立事务；
     * 状态推进统一由 upsert 的 allowedFrom CAS 保证并发安全。
     * <p>
     * 例外：REFUND_EXECUTE 需要 for update 串行化「额度校验 → 出款 → 回写」，事务由
     * RefundExecuteProcessor 自己开启，避免把行锁范围扩散到其它动作。
     * <p>
     * 建单（CREATE）尚无支付单可加载；以退款单定位的动作（REFUND_EXECUTE）不预加载支付单，
     * 退款单校验与支付单加载由处理器自行完成。
     */
    @Override
    public PayOrderProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        PayOrderProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 建单时支付单还不存在、执行退款由退款单定位，这两类动作不预加载支付单
        PayOrderDTO order = action.isLoadOrder()
                ? requireOrder(req.getId(), req.getPayNo())
                : null;

        PayOrderProcessor processor = applicationContext.getBean(action.getProcessor());
        return processor.process(PayOrderProcessor.ProcessContext.builder()
                .action(action)
                .order(order)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
    }

    /**
     * 渠道异步支付通知：验签 + 幂等 + 状态流转 + 落通知日志。
     * <p>
     * 回调由渠道触发、不由调用者选择，因此不走 process 的 Action 分发；
     * 通知一律以系统身份落库（{@link WebOperator#SYS}）。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public PayOrderDTO callback(CallbackReq req) {
        Zssert.checkNonNull(req, "支付通知不能为空");
        Zssert.checkStringNotEmpty(req.getPayNo(), "支付单号不能为空");
        Zssert.checkNonNull(req.getSuccess(), "支付结果不能为空");
        PayOrderDTO order = requireOrder(null, req.getPayNo());

        PayChannelService.PayChannelVO channelVO = payChannelService.getProcessorByCode(
                Optional.ofNullable(req.getChannelCode()).orElse(order.getChannelCode()));
        PayChannelService.PayChannelDTO channel = channelVO.getChannel();
        Zssert.check(channel.getCode().equals(order.getChannelCode()), ResultCode.INVALID_PARAMS,
                "通知渠道[%s]与支付单渠道[%s]不一致", channel.getCode(), order.getChannelCode());

        // 验签必须早于任何判定：验签通过的报文才可信。
        // 若把幂等检查放在验签之前，内部调用方（事件 / Job / Feign）拿一个已存在的
        // channelCallbackNo 就能在未验签的情况下让方法返回当前单据，等同于静默成功
        PayChannelProcessor processor = channelVO.getProcessor();
        if (!processor.verifyCallback(req.getHeaders(), req.getBody(), channel, req.getSign())) {
            recordCallbackLog(order, channel, req, PayRequestLog.Status.FAILED, "通知验签失败");
            throw ResultCode.INVALID_PARAMS.toException("支付通知验签失败");
        }

        // 渠道通知幂等：同一渠道通知ID只处理一次，且必须确认该通知的期望结果已落到单据上。
        // 只判「通知日志是否存在」是不够的：通知日志走独立事务（REQUIRES_NEW）提交，
        // 业务状态推进失败回滚时日志不会消失，据此静默返回会让渠道停止重投，
        // 而单据状态永远卡在旧状态（幽灵幂等），最终账实不符且无人发现
        if (payRequestLogService.existsByLogNo(req.getChannelCallbackNo())
                && isCallbackApplied(order, req)) {
            log.info("支付通知重复投递，已忽略: payNo={}, channelCallbackNo={}, status={}",
                    order.getPayNo(), req.getChannelCallbackNo(), order.getStatus());
            return order;
        }

        if (order.getStatus().isPaid()) {
            recordCallbackLog(order, channel, req, PayRequestLog.Status.IGNORED, "支付单已支付，重复通知已忽略");
            return order;
        }
        // 已关闭订单收到「支付成功」通知：渠道实际已扣款（如关单请求失败但用户仍完成支付），
        // 标记异常单交人工 / 自动退款；不能抛错，否则只会让渠道无限重投而问题继续悬空
        if (order.getStatus() == PayOrder.Status.CLOSED && Boolean.TRUE.equals(req.getSuccess())) {
            recordCallbackLog(order, channel, req, PayRequestLog.Status.IGNORED,
                    "已关闭订单收到支付成功通知，标记异常单待处理");
            log.error("支付单已关闭但渠道已支付，需人工或自动退款: scene=渠道通知, payNo={}, channelOrderNo={}, amount={}",
                    order.getPayNo(), req.getChannelOrderNo(), req.getAmount());
            // 已关闭才允许打异常位：期间若已被补单成功，CAS 不生效，异常位不会误打
            PayOrderDTO abnormal = upsert(UpsertReq.builder()
                    .order(PayOrder.builder()
                            .id(order.getId())
                            .channelOrderNo(req.getChannelOrderNo())
                            .build())
                    .allowedFrom(EnumSet.of(PayOrder.Status.CLOSED))
                    .enableFeatures(EnumSet.of(PayOrder.Feature.ABNORMAL))
                    .scene("渠道通知")
                    .operator(WebOperator.SYS)
                    .build()).getOrder();
            if (!abnormal.getFeatures().contains(PayOrder.Feature.ABNORMAL)) {
                log.warn("支付单状态已变化，异常标记跳过: payNo={}, actual={}", order.getPayNo(), abnormal.getStatus());
            }
            return abnormal;
        }

        // 渠道关闭通知：未支付单据直接关闭；已关闭视为幂等（已支付已在上面提前返回）
        if (Boolean.TRUE.equals(req.getClosed())) {
            recordCallbackLog(order, channel, req, PayRequestLog.Status.SUCCESS, "渠道关闭通知");
            return upsert(UpsertReq.builder()
                    .order(PayOrder.builder()
                            .id(order.getId())
                            .status(PayOrder.Status.CLOSED)
                            .channelOrderNo(Optional.ofNullable(req.getChannelOrderNo()).orElse(order.getChannelOrderNo()))
                            .build())
                    .allowedFrom(PayOrder.Status.CLOSED.getPrev())
                    .scene("渠道关闭通知")
                    .operator(WebOperator.SYS)
                    .build()).getOrder();
        }

        Zssert.check(order.getStatus() != PayOrder.Status.CLOSED, ResultCode.INVALID_PARAMS,
                "支付订单[%s]已关闭，不接受支付通知", order.getPayNo());

        if (!Boolean.TRUE.equals(req.getSuccess())) {
            recordCallbackLog(order, channel, req, PayRequestLog.Status.SUCCESS, "渠道通知支付失败");
            return upsert(UpsertReq.builder()
                    .order(PayOrder.builder()
                            .id(order.getId())
                            .status(PayOrder.Status.FAILED)
                            .channelOrderNo(order.getChannelOrderNo())
                            .build())
                    .allowedFrom(PayOrder.Status.FAILED.getPrev())
                    .scene("渠道支付失败通知")
                    .operator(WebOperator.SYS)
                    .build()).getOrder();
        }

        // 金额必填：缺失时不能默认等于订单金额，否则金额校验形同虚设
        Zssert.checkNonNull(req.getAmount(), ResultCode.INVALID_PARAMS, "支付通知金额不能为空");
        Zssert.check(req.getAmount().compareTo(order.getAmount()) == 0, ResultCode.INVALID_PARAMS,
                "通知金额[%s]与支付单金额[%s]不一致", req.getAmount(), order.getAmount());

        recordCallbackLog(order, channel, req, PayRequestLog.Status.SUCCESS, "支付成功");
        return upsert(UpsertReq.builder()
                .order(PayOrder.builder()
                        .id(order.getId())
                        .status(PayOrder.Status.SUCCESS)
                        .paidAmount(req.getAmount())
                        .channelOrderNo(Optional.ofNullable(req.getChannelOrderNo()).orElse(order.getChannelOrderNo()))
                        .payTime(Optional.ofNullable(req.getCallbackTime()).orElse(LocalDateTime.now()))
                        .build())
                .allowedFrom(PayOrder.Status.SUCCESS.getPrev())
                .scene("渠道支付成功通知")
                .operator(WebOperator.SYS)
                .build()).getOrder();
    }

    /**
     * 该渠道通知的期望结果是否已经落到单据上。
     * <p>
     * 幂等判定必须以此为准而非仅看通知日志：日志独立于业务事务提交，
     * 存在日志不等于处理成功，必须同时确认单据已到达通知期望的终态。
     */
    private boolean isCallbackApplied(PayOrderDTO order, CallbackReq req) {
        if (Boolean.TRUE.equals(req.getClosed())) {
            return order.getStatus() == PayOrder.Status.CLOSED;
        }
        if (!Boolean.TRUE.equals(req.getSuccess())) {
            return order.getStatus() == PayOrder.Status.FAILED;
        }
        // 支付成功通知：单据可能已因后续退款进入部分退款 / 全额退款，都算已应用
        return order.getStatus().isPaid();
    }

    /**
     * 记录「渠道通知我方」的日志：验签失败 / 重复通知 / 已关闭异常 / 正常成功都留痕。
     * <p>
     * 日志使用独立事务，业务回滚不会丢日志；记日志失败也不能影响通知处理结果。
     */
    private void recordCallbackLog(PayOrderDTO order, PayChannelService.PayChannelDTO channel,
                                   CallbackReq req, PayRequestLog.Status status, String message) {
        Map<String, Object> headers = req.getHeaders() == null ? null : new LinkedHashMap<>(req.getHeaders());
        try {
            payRequestLogService.record(PayRequestLogService.RecordReq.builder()
                    .direction(PayRequestLog.Direction.CALLBACK)
                    .action(PayRequestLog.Action.PAY_CALLBACK)
                    .channelCode(channel.getCode())
                    .refType(PayRequestLog.RefType.PAY)
                    .refNo(order.getPayNo())
                    .bizNo(order.getBizNo())
                    .channelOrderNo(req.getChannelOrderNo())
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
            log.warn("支付通知日志记录失败: payNo={}", order.getPayNo(), e);
        }
    }

    /**
     * 退款后刷新支付单：按已成功的退款单重算已退金额，并推进支付单退款状态。
     * <p>
     * 属于内部状态收敛（执行退款 / 退款通知触发），不是外部服务发起的动作，因此不走 process 分发。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public PayOrderDTO refreshRefundInfo(Long payOrderId) {
        Zssert.checkNonNull(payOrderId, "支付订单ID不能为空");
        PayOrderDTO oldValue = requireOrder(payOrderId, null);

        // 按已成功的退款单汇总，避免自增累加带来的重复计数
        List<PayRefund> refunds = payRefundMapper.selectList(Wrappers.<PayRefund>lambdaQuery()
                .select(PayRefund::getRefundAmount)
                .eq(PayRefund::getPayOrderId, payOrderId)
                .eq(PayRefund::getStatus, PayRefund.Status.SUCCESS)
                .last("limit 10000"));
        BigDecimal refunded = refunds.stream()
                .map(PayRefund::getRefundAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        PayOrder.Status newStatus = oldValue.getStatus();
        if (refunded.signum() > 0 && oldValue.getStatus().isPaid()) {
            newStatus = refunded.compareTo(oldValue.getAmount()) >= 0
                    ? PayOrder.Status.REFUNDED : PayOrder.Status.PARTIAL_REFUNDED;
        }
        return upsert(UpsertReq.builder()
                .order(PayOrder.builder()
                        .id(payOrderId)
                        .refundAmount(refunded)
                        .status(newStatus)
                        .build())
                .scene("退款刷新支付单")
                .operator(WebOperator.SYS)
                .build()).getOrder();
    }

    /**
     * 按 ID 或支付单号加载支付单（不存在直接抛业务异常）。
     */
    private PayOrderDTO requireOrder(Long id, String payNo) {
        Zssert.isTrue(id != null || StringUtils.hasText(payNo), "支付订单ID与支付单号不能同时为空");
        return payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                .id(id)
                .payNo(StringUtils.hasText(payNo) ? payNo : null)
                .build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("支付订单不存在"));
    }
}
