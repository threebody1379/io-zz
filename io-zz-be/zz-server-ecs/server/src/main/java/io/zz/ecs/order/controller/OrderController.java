package io.zz.ecs.order.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.order.entity.Order;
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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 订单管理端接口。
 */
@RestController
@RequestMapping("/order")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> orderStatuses = Arrays.stream(Order.OrderStatus.values())
                .map(e -> WebOption.builder()
                        .code(e.getCode())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(Order.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("orderStatuses", orderStatuses, "features", features);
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
        return orderService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OrderService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return orderService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody OrderService.StatReq req) {
        return orderService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String orderNo;
        Long memberId;
        String memberName;
        BigDecimal totalAmount;
        BigDecimal payAmount;
        String orderStatus;
        String receiverName;
        String receiverPhone;
        String receiverAddress;
        Set<Order.Feature> enabledFeatures;
        Set<Order.Feature> disabledFeatures;
        List<OrderItem> items;

        public OrderService.UpsertReq toReq(WebOperator operator) {
            return OrderService.UpsertReq.builder()
                    .order(Order.builder()
                            .id(id)
                            .orderNo(orderNo)
                            .memberId(memberId)
                            .memberName(memberName)
                            .totalAmount(totalAmount)
                            .payAmount(payAmount)
                            .orderStatus(orderStatus)
                            .receiverName(receiverName)
                            .receiverPhone(receiverPhone)
                            .receiverAddress(receiverAddress)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .items(items)
                    .scene("更新订单")
                    .operator(operator)
                    .build();
        }
    }
}
