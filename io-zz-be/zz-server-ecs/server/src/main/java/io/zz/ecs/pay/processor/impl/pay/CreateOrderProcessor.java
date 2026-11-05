package io.zz.ecs.pay.processor.impl.pay;

import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.enums.Currency;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 建单：创建一张 INIT 支付单，支付单号由后端生成。
 * <p>
 * 建单是支付单生命周期的起点，此时单据还不存在，故入口不为本动作预加载支付单；
 * 金额、渠道、支付场景等在一次建单时快照落库，后续不允许通过改单变更，
 * 资金 / 状态流转一律走各自的动作（PREPAY / MICROPAY / CLOSE / REFUND ...）。
 * <p>
 * 建单校验与落库复用 {@link PayOrderService#upsert}（仅内部调用，不通过 Controller 暴露）：支付单号生成、
 * 终端反查渠道、渠道场景快照、OFFLINE 门店校验与事件广播都只在这一处实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CreateOrderProcessor implements PayOrderProcessor {
    private final PayOrderService payOrderService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        // 建单是新增单据：带上 id / payNo 说明调用方把建单和后续动作搞混了，直接拒绝而不是静默建新单
        Map<String, Object> params = Optional.ofNullable(context.getParams()).orElse(Map.of());
        Zssert.isTrue(params.get("id") == null, "建单不需要传 id");
        Zssert.isTrue(params.get("payNo") == null, "建单不需要传 payNo");
        Param param = context.params(Param.class);

        PayOrderDTO created = payOrderService.upsert(PayOrderService.UpsertReq.builder()
                .order(PayOrder.builder()
                        .bizType(param.getBizType())
                        .bizNo(param.getBizNo())
                        .tradeScene(param.getTradeScene())
                        .channelCode(param.getChannelCode())
                        .merchantId(param.getMerchantId())
                        .storeId(param.getStoreId())
                        .terminalNo(param.getTerminalNo())
                        .cashierId(param.getCashierId())
                        .memberId(param.getMemberId())
                        .subject(param.getSubject())
                        .body(param.getBody())
                        .amount(param.getAmount())
                        .currency(param.getCurrency())
                        .callbackUrl(param.getCallbackUrl())
                        .expireTime(param.getExpireTime())
                        .remark(param.getRemark())
                        .build())
                .enableFeatures(param.getEnabledFeatures())
                .disableFeatures(param.getDisabledFeatures())
                .allowRepeatedPay(param.getAllowRepeatedPay())
                .scene("支付单建单")
                .operator(context.getOperator())
                .build()).getOrder();

        log.info("支付单建单: payNo={}, bizNo={}, amount={}", created.getPayNo(), created.getBizNo(), created.getAmount());
        return ProcessResult.success(created);
    }

    /**
     * 本动作参数（CREATE）：只声明建单需要的字段，id / payNo 等定位字段对建单无效。
     */
    @Data
    public static class Param {
        /** 业务类型：开放字符串，如 ORDER-订单支付 / RECHARGE-充值 */
        private String bizType;
        /** 业务单号（业务侧单据号） */
        private String bizNo;
        /** 交易场景：ONLINE-线上 / OFFLINE-线下门店（默认 ONLINE） */
        private PayOrder.TradeScene tradeScene;
        /** 支付渠道编码（与 terminalNo 二选一：传终端时由终端绑定的渠道反查） */
        private String channelCode;
        /** 商户ID（merchant.id；传门店时由门店档案回查覆盖） */
        private Long merchantId;
        /** 门店ID（merchant_store.id，线下支付必填；pay 侧按 ID 回查门店档案与归属商户） */
        private Long storeId;
        /** 终端号 / 设备号（线下收银台、自助机） */
        private String terminalNo;
        /** 收银员ID（线下） */
        private Long cashierId;
        /** 会员ID */
        private Long memberId;
        /** 支付标题 */
        private String subject;
        /** 支付描述 */
        private String body;
        /** 应付金额（必填，大于0） */
        private BigDecimal amount;
        /** 币种（默认 CNY） */
        private Currency currency;
        /** 渠道异步通知地址（为空时使用渠道配置里的 callbackUrl） */
        private String callbackUrl;
        /** 支付过期时间（默认建单后 30 分钟） */
        private LocalDateTime expireTime;
        /** 备注 */
        private String remark;
        /** 建单即打上的特性位 */
        private Set<PayOrder.Feature> enabledFeatures;
        /** 建单即显式关闭的特性位 */
        private Set<PayOrder.Feature> disabledFeatures;
        /**
         * 是否允许同一业务单继续开新单（组合支付 / 分次收款）。
         * 默认不允许：一个业务单只允许一张成功支付单。
         */
        private Boolean allowRepeatedPay;
    }
}
