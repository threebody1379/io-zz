package io.zz.ecs.order.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderDiscount;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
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
import java.util.Set;

/**
 * 订单中心管理端接口。
 * <p>
 * 金额（商品金额 / 优惠 / 应付 / 实收）一律由后端根据明细与优惠计算，请求体不接受金额字段。
 */
@RestController
@RequestMapping("/order")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;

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
