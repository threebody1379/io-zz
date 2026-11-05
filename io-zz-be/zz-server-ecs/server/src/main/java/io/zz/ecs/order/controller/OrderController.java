package io.zz.ecs.order.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderDiscount;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.enums.Currency;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.redis.lock.DistributedLock;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 订单中心接口：查询走标准 page / list / detail / stat，
 * 交易类动作（下单 / 发起支付）统一走 {@code /process} 按 {@code action} 分发，不再提供 upsert 写入口。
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
     * {@code {"action":"CREATE","memberId":1,"merchantId":1,"storeId":1,"receiverAddressId":1,"items":[{"skuId":1,"quantity":2}]}}、
     * {@code {"action":"PAY","orderNo":"OD...","channelCode":"mock-native","clientIp":"1.2.3.4"}}、
     * {@code {"action":"FULFILL","id":1,"itemIds":[3],"status":"COMPLETED"}}（按明细分批履约）。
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
        List<WebOption> itemTypes = Arrays.stream(Sku.ProductType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        // 与 /goods/sku/web-options 同口径：收银台据此按商品类型推导可用履约方式
                        .ext(Map.of("availableDeliveryTypes", e.getAvailableDeliveryTypes().stream()
                                .map(Enum::name).toList()))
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
        List<WebOption> deliveryTypes = Arrays.stream(Sku.DeliveryType.values())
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
        List<WebOption> currencies = Arrays.stream(Currency.values())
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
        List<WebOption> fulfillStatuses = Arrays.stream(OrderItem.FulfillStatus.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        // 字典超过 10 项，Map.of 无对应重载，用 ofEntries；显式声明 value 为 Object 以匹配返回类型
        return Map.<String, Object>ofEntries(
                Map.entry("itemTypes", itemTypes),
                Map.entry("sourcePlatforms", sourcePlatforms),
                Map.entry("tradeScenes", tradeScenes),
                Map.entry("deliveryTypes", deliveryTypes),
                Map.entry("statuses", statuses),
                Map.entry("payStatuses", payStatuses),
                Map.entry("currencies", currencies),
                Map.entry("features", features),
                Map.entry("discountTypes", discountTypes),
                Map.entry("discountBearers", discountBearers),
                Map.entry("fulfillStatuses", fulfillStatuses));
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

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody OrderService.StatReq req) {
        return orderService.stat(req);
    }

}
