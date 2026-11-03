package io.zz.ecs.order.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderDiscount;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.redis.lock.DistributedLock;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 订单中心接口：查询 / 维护走标准 page / list / detail / upsert / stat，
 * 交易类动作（下单 / 发起支付）统一走 {@code /process} 按 {@code action} 分发。
 * <p>
 * 金额（商品金额 / 优惠 / 应付 / 实收）一律由后端根据明细与优惠计算，请求体不接受金额字段。
 */
@RestController
@RequestMapping("/order")
@RequiredArgsConstructor
public class OrderController {
    /** 处理动作的分布式锁场景，最终 key 形如 {@code 服务名:环境:support:lock:order:process:id:1} */
    private static final String LOCK_SCENE = "order:process";

    private final OrderService orderService;
    private final DistributedLock distributedLock;

    /**
     * 统一动作入口：下单 / 发起支付都从这里按 {@code action} 分发（{@link OrderProcessor.Action}）。
     * <p>
     * 请求体即动作参数，例如
     * {@code {"action":"CREATE","memberId":1,"merchantId":1,"receiverAddressId":1,"items":[{"skuId":1,"quantity":2}]}}、
     * {@code {"action":"PAY","orderNo":"OD...","channelCode":"mock-native","clientIp":"1.2.3.4"}}。
     * 各处理器只解析自己需要的字段，未识别字段忽略。
     * <p>
     * 整个分发过程持有分布式锁：优先按订单（{@code id} → {@code orderNo}）加锁，
     * 无法定位订单时（如下单）退化为按操作人加锁，避免重复提交导致重复下单 / 重复开支付单。
     */
    @PostMapping("/process")
    public OrderProcessor.ProcessResult process(@RequestBody Map<String, Object> params, WebOperator operator) {
        Object actionValue = params.get("action");
        Zssert.checkNonNull(actionValue, "处理动作不能为空");

        OrderProcessor.Action action;
        try {
            action = OrderProcessor.Action.valueOf(String.valueOf(actionValue));
        } catch (IllegalArgumentException e) {
            throw ResultCode.INVALID_PARAMS.toException("不支持的处理动作: " + actionValue);
        }

        Long id = Optional.ofNullable(params.get("id"))
                .map(String::valueOf).map(Long::valueOf).orElse(null);
        String orderNo = Optional.ofNullable(params.get("orderNo"))
                .map(String::valueOf).filter(StringUtils::hasText).orElse(null);

        return distributedLock.execute(LOCK_SCENE, lockBizKey(id, orderNo, operator), () -> {
            OrderProcessor.ProcessResult result = orderService.process(OrderService.ProcessReq.builder()
                    .action(action)
                    .id(id)
                    .orderNo(orderNo)
                    .params(params)
                    .operator(operator)
                    .build());
            // 处理器用异常表达失败，success=false 是保留给「业务失败但不算异常」的场景
            if (!Boolean.TRUE.equals(result.getSuccess())) {
                throw ResultCode.INVALID_PARAMS.toException(result.getMsg());
            }
            return result;
        });
    }

    /**
     * 锁粒度：有 {@code id} 锁订单、否则用 {@code orderNo}，都没有时退化为操作人维度。
     * <p>
     * 下单没有订单标识，必须按操作人加锁：否则同一用户的并发下单会同时通过 Service 内的幂等判定。
     */
    private String lockBizKey(Long id, String orderNo, WebOperator operator) {
        if (id != null) {
            return "id:" + id;
        }
        if (StringUtils.hasText(orderNo)) {
            return "orderNo:" + orderNo;
        }
        String operatorKey = Optional.ofNullable(operator)
                .map(WebOperator::getOperatorId)
                .map(String::valueOf)
                .or(() -> Optional.ofNullable(operator)
                        .map(WebOperator::getOperatorName)
                        .filter(StringUtils::hasText))
                .orElse("anonymous");
        return "operator:" + operatorKey;
    }

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> orderTypes = Arrays.stream(Order.OrderType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> sourcePlatforms = Arrays.stream(Order.Platform.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> tradeScenes = Arrays.stream(Order.TradeScene.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(Order.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> payStatuses = Arrays.stream(Order.PayStatus.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> currencies = Arrays.stream(Order.Currency.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(Order.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> discountTypes = Arrays.stream(OrderDiscount.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> discountBearers = Arrays.stream(OrderDiscount.Bearer.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("orderTypes", orderTypes, "sourcePlatforms", sourcePlatforms,
                "tradeScenes", tradeScenes, "statuses", statuses, "payStatuses", payStatuses,
                "currencies", currencies, "features", features,
                "discountTypes", discountTypes, "discountBearers", discountBearers);
    }

    @PostMapping("/page")
    public IPage<OrderService.OrderDTO> page(@RequestBody OrderService.PageReq req) {
        return orderService.page(req);
    }

    @PostMapping("/list")
    public List<OrderService.OrderDTO> list(@RequestBody OrderService.ListReq req) {
        return orderService.list(req);
    }

    @PostMapping("/detail")
    public OrderService.OrderDTO detail(@RequestBody OrderService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedItems(true);
        req.setNeedDiscounts(true);
        req.setNeedPayments(true);
        req.setNeedMerchant(true);
        return orderService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OrderService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                         WebOperator operator) {
        return orderService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody OrderService.StatReq req) {
        return orderService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * <p>
     * 单号留空由后端生成（{@code OD + 雪花ID}）；建单时状态恒为待支付，
     * 明细 / 优惠的小计与实付由后端计算，故不接收 amount / payAmount / totalAmount 等衍生字段。
     */
    @Data
    static class UpsertReq {
        Long id;
        String orderNo;
        Order.OrderType orderType;
        Order.Platform sourcePlatform;
        Long merchantId;
        Long memberId;
        Order.TradeScene tradeScene;
        Order.Status status;
        Order.PayStatus payStatus;
        Order.Currency currency;
        BigDecimal freightAmount;

        String receiverName;
        String receiverPhone;
        String receiverProvince;
        String receiverProvinceCode;
        String receiverCity;
        String receiverCityCode;
        String receiverDistrict;
        String receiverDistrictCode;
        String receiverTown;
        String receiverTownCode;
        String receiverDetail;

        String buyerRemark;
        String sellerRemark;
        String remark;
        String cancelReason;

        LocalDateTime orderTime;
        LocalDateTime payTime;
        LocalDateTime deliveryTime;
        LocalDateTime finishTime;
        LocalDateTime cancelTime;
        LocalDateTime closeTime;

        Set<Order.Feature> enabledFeatures;
        Set<Order.Feature> disabledFeatures;

        /** 订单明细：建单必填；null 表示不修改 */
        List<OrderItem> items;
        /** 订单优惠：null 表示不修改，空数组表示清空 */
        List<OrderDiscount> discounts;

        public OrderService.UpsertReq toReq(WebOperator operator) {
            return OrderService.UpsertReq.builder()
                    .order(Order.builder()
                            .id(id)
                            .orderNo(orderNo)
                            .orderType(orderType)
                            .sourcePlatform(sourcePlatform)
                            .merchantId(merchantId)
                            .memberId(memberId)
                            .tradeScene(tradeScene)
                            .status(status)
                            .payStatus(payStatus)
                            .currency(currency)
                            .freightAmount(freightAmount)
                            .receiverName(receiverName)
                            .receiverPhone(receiverPhone)
                            .receiverProvince(receiverProvince)
                            .receiverProvinceCode(receiverProvinceCode)
                            .receiverCity(receiverCity)
                            .receiverCityCode(receiverCityCode)
                            .receiverDistrict(receiverDistrict)
                            .receiverDistrictCode(receiverDistrictCode)
                            .receiverTown(receiverTown)
                            .receiverTownCode(receiverTownCode)
                            .receiverDetail(receiverDetail)
                            .buyerRemark(buyerRemark)
                            .sellerRemark(sellerRemark)
                            .remark(remark)
                            .cancelReason(cancelReason)
                            .orderTime(orderTime)
                            .payTime(payTime)
                            .deliveryTime(deliveryTime)
                            .finishTime(finishTime)
                            .cancelTime(cancelTime)
                            .closeTime(closeTime)
                            .build())
                    .items(items)
                    .discounts(discounts)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新订单")
                    .operator(operator)
                    .build();
        }
    }
}
