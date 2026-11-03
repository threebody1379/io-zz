package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.service.MerchantService;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.processor.order.AbstractOrderProcessor;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 发起支付：订单侧只决定「付多少、付给谁」，支付单的建单 / 唤起 / 状态流转全部转交支付中心。
 * <p>
 * 支付单与订单的关联约定：{@code pay_order.biz_type = "ORDER"}、{@code pay_order.biz_no = order.order_no}，
 * 订单号创建后不可变，适合作为长久的业务标识。
 * <p>
 * 金额口径：建支付单时取「应付金额 - 已收金额」，部分支付（定金 + 尾款）场景下每次只付剩余部分。
 */
@Slf4j
@Component
public class OrderPrepayProcessor extends AbstractOrderProcessor {

    private final PayOrderService payOrderService;
    private final PayOrderQueryService payOrderQueryService;
    private final MerchantService merchantService;

    public OrderPrepayProcessor(OrderService orderService, OrderLogService orderLogService,
                                PayOrderService payOrderService, PayOrderQueryService payOrderQueryService,
                                MerchantService merchantService) {
        super(orderService, orderLogService);
        this.payOrderService = payOrderService;
        this.payOrderQueryService = payOrderQueryService;
        this.merchantService = merchantService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderService.OrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);
        Zssert.checkStringNotEmpty(param.getChannelCode(), "支付渠道不能为空");
        checkPayable(order);

        BigDecimal waitPay = waitPayAmount(order);

        // 该订单已有的支付单：一次查出，用于「已付待回写」防护与「未关闭单复用」
        List<PayOrderQueryService.PayOrderDTO> pays = payOrderQueryService.list(
                PayOrderQueryService.ListReq.builder()
                        .bizType(OrderPayService.BIZ_TYPE_ORDER)
                        .bizNo(order.getOrderNo())
                        .orderByAsc(List.of(PayOrder::getId))
                        .limitSize(20)
                        .build());

        // 支付中心已成功但订单回写还没到（事件延迟）时不能再建新单，否则会重复支付
        List<PayOrderQueryService.PayOrderDTO> paidPays = pays.stream()
                .filter(e -> e.getStatus() == PayOrder.Status.SUCCESS)
                .toList();
        if (!paidPays.isEmpty()) {
            throw ResultCode.INVALID_PARAMS.toException("订单[%s]已有支付成功的支付单[%s]，支付结果处理中，请稍后刷新",
                    order.getOrderNo(), paidPays.get(0).getPayNo());
        }

        // 幂等：同渠道、同金额、未关闭的支付单直接复用，避免用户重复点击开出多张支付单
        PayOrderQueryService.PayOrderDTO exist = pays.stream()
                .filter(e -> Objects.equals(e.getChannelCode(), param.getChannelCode()))
                .filter(e -> e.getStatus() == PayOrder.Status.INIT || e.getStatus() == PayOrder.Status.PAYING)
                .filter(e -> e.getAmount() != null && e.getAmount().compareTo(waitPay) == 0)
                .findFirst().orElse(null);

        Long payOrderId;
        if (exist != null) {
            payOrderId = exist.getId();
            log.info("复用未完成支付单: orderNo={}, payNo={}, status={}",
                    order.getOrderNo(), exist.getPayNo(), exist.getStatus());
        } else {
            payOrderId = createPayOrder(order, waitPay, param.getChannelCode(), context);
        }

        // 唤起支付：买家标识 / 回跳地址只用于本次下单，不落库
        Map<String, Object> prepayParams = new LinkedHashMap<>();
        prepayParams.put("id", payOrderId);
        putIfHasText(prepayParams, "openId", param.getOpenId());
        putIfHasText(prepayParams, "buyerId", param.getBuyerId());
        putIfHasText(prepayParams, "clientIp", param.getClientIp());
        putIfHasText(prepayParams, "returnUrl", param.getReturnUrl());

        PayOrderProcessor.ProcessResult prepaid = payOrderService.process(PayOrderService.ProcessReq.builder()
                .action(PayOrderProcessor.Action.PREPAY)
                .id(payOrderId)
                .params(prepayParams)
                .operator(context.getOperator())
                .build());
        Zssert.check(Boolean.TRUE.equals(prepaid.getSuccess()), ResultCode.INVALID_PARAMS,
                "发起支付失败: {}", prepaid.getMsg());

        PayOrderQueryService.PayOrderDTO payOrder = prepaid.getOrder();
        Map<String, Object> prepayData = Optional.ofNullable(prepaid.getData()).orElse(Map.of());

        // 对外返回：支付单号 + 唤起参数（或主扫二维码），结构与动作无关的通用字段放在 data 里
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("payNo", payOrder.getPayNo());
        data.put("payStatus", payOrder.getStatus().name());
        data.put("payAmount", payOrder.getAmount());
        Optional.ofNullable(prepayData.get("payParams")).ifPresent(e -> data.put("payParams", e));
        Optional.ofNullable(prepayData.get("codeUrl")).ifPresent(e -> data.put("codeUrl", e));
        return ProcessResult.success(order, data);
    }

    /**
     * 建支付单：金额按订单待付金额快照，biz_no 存订单号；线下订单需要门店编码对齐 pay_order.store_no。
     */
    private Long createPayOrder(OrderService.OrderDTO order, BigDecimal amount, String channelCode,
                                ProcessContext context) {
        PayOrder.TradeScene tradeScene = Optional.ofNullable(order.getTradeScene())
                .map(e -> PayOrder.TradeScene.valueOf(e.name()))
                .orElse(PayOrder.TradeScene.ONLINE);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("bizType", OrderPayService.BIZ_TYPE_ORDER);
        params.put("bizNo", order.getOrderNo());
        params.put("tradeScene", tradeScene.name());
        params.put("channelCode", channelCode);
        params.put("memberId", order.getMemberId());
        params.put("subject", "订单 " + order.getOrderNo());
        params.put("body", orderBody(order));
        params.put("amount", amount);
        params.put("currency", Optional.ofNullable(order.getCurrency()).map(Enum::name)
                .orElse(PayOrder.Currency.CNY.name()));
        params.put("expireTime", order.getExpireTime());
        // 线下门店支付必须带门店编码：订单只存 merchant_id，编码按商户档案回查
        if (tradeScene == PayOrder.TradeScene.OFFLINE) {
            Merchant merchant = merchantService.list(MerchantService.ListReq.builder()
                            .id(order.getMerchantId())
                            .build())
                    .stream().findFirst().orElse(null);
            Zssert.checkNonNull(merchant, ResultCode.ENTITY_NOT_FOUND, "线下支付必须关联商户档案");
            params.put("storeNo", merchant.getCode());
        }

        PayOrderProcessor.ProcessResult created = payOrderService.process(PayOrderService.ProcessReq.builder()
                .action(PayOrderProcessor.Action.CREATE)
                .params(params)
                .operator(context.getOperator())
                .build());
        Zssert.check(Boolean.TRUE.equals(created.getSuccess()), ResultCode.INVALID_PARAMS,
                "创建支付单失败: {}", created.getMsg());
        log.info("订单建支付单: orderNo={}, payNo={}, amount={}",
                order.getOrderNo(), created.getOrder().getPayNo(), amount);
        return created.getOrder().getId();
    }

    /**
     * 支付描述：取明细首行商品名，多行时补「等 N 件」。
     */
    private String orderBody(OrderService.OrderDTO order) {
        String firstName = Optional.ofNullable(order.getItems()).orElse(List.of()).stream()
                .map(OrderItem::getProductName)
                .filter(StringUtils::isNotBlank)
                .findFirst().orElse(null);
        if (firstName == null) {
            return order.getOrderNo();
        }
        int count = Optional.ofNullable(order.getItemCount()).orElse(0);
        return count > 1 ? firstName + " 等 " + count + " 件" : firstName;
    }

    private void putIfHasText(Map<String, Object> params, String key, String value) {
        Optional.ofNullable(value).filter(StringUtils::isNotBlank).ifPresent(e -> params.put(key, e));
    }

    /**
     * 支付参数：订单由入口按 id / orderNo 预加载，这里只声明渠道与唤起收银台所需字段。
     */
    @Data
    public static class Param {
        /** 支付渠道编码（pay_channel.code，如 wxpay-mini / mock-native） */
        private String channelCode;
        /** 微信 JSAPI / 小程序支付必填（仅内存传递，不落库） */
        private String openId;
        /** 支付宝 JSAPI 支付必填（仅内存传递，不落库） */
        private String buyerId;
        /** 下单客户端IP */
        private String clientIp;
        /** H5 / APP 支付完成后的回跳地址 */
        private String returnUrl;
    }
}
