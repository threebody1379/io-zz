package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.goods.service.SpuSkuService;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.order.AbstractOrderProcessor;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 生成换货单（内部动作 {@code EXCHANGE_CREATE}）：由原订单生成一张新订单，不创建售后单。
 * <p>
 * 只允许订单动作层 / 售后动作层内部调用：{@code EXCHANGE} 申请换货时生成免支付换货单，
 * 售后审核发现历史手工申请未带换货单时补建。管理端不直接暴露该动作。
 * <p>
 * 售后换货（{@code free=true}）生成 0 元免支付单：明细金额置 0、不设支付超时，
 * 由 {@code ExchangeSendAfterSaleProcessor} 确认「已支付」并触发履约发出新货。
 */
@Slf4j
@Component
public class CreateExchangeOrderProcessor extends AbstractOrderProcessor {

    /** 待支付超时时间（分钟）：普通换货建单沿用原订单规则；免支付换货单不设超时 */
    private static final long PAY_EXPIRE_MINUTES = 30;

    private final SpuSkuService skuService;

    public CreateExchangeOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                                        SpuSkuService skuService) {
        super(orderService, orderLogService);
        this.skuService = skuService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderService.OrderDTO origin = context.requireOrder();
        Param param = context.params(Param.class);

        SpuSku.DeliveryType physicalDefault = Optional.ofNullable(origin.getItems()).orElse(List.of()).stream()
                .filter(i -> i.getItemType() == null || !i.getItemType().isVirtual())
                .map(OrderItem::getDeliveryType)
                .filter(e -> e != null)
                .findFirst()
                .orElse(SpuSku.DeliveryType.PICKUP);
        List<OrderItem> items = Optional.ofNullable(param.getItems()).filter(e -> !e.isEmpty())
                .map(reqItems -> snapshotBySku(reqItems, physicalDefault))
                .orElseGet(() -> copyFromOrigin(origin));
        Zssert.check(!items.isEmpty(), ResultCode.INVALID_PARAMS, "换货商品不能为空");
        boolean free = Boolean.TRUE.equals(param.getFree());
        if (free) {
            items.forEach(e -> e.setPrice(BigDecimal.ZERO));
        }

        LocalDateTime now = LocalDateTime.now();
        Order order = Order.builder()
                .merchantId(origin.getMerchantId())
                .storeId(origin.getStoreId())
                .memberId(origin.getMemberId())
                .sourcePlatform(origin.getSourcePlatform())
                .tradeScene(origin.getTradeScene())
                .currency(origin.getCurrency())
                .freightAmount(BigDecimal.ZERO)
                .buyerRemark(param.getRemark())
                .orgId(origin.getOrgId())
                .orgName(origin.getOrgName())
                .itemCount(items.size())
                .totalQuantity(items.stream().mapToInt(OrderItem::getQuantity).sum())
                .orderTime(now)
                .expireTime(free ? null : now.plusMinutes(PAY_EXPIRE_MINUTES))
                .build();
        order.setReceiverName(origin.getReceiverName());
        order.setReceiverPhone(origin.getReceiverPhone());
        order.setReceiverProvince(origin.getReceiverProvince());
        order.setReceiverProvinceCode(origin.getReceiverProvinceCode());
        order.setReceiverCity(origin.getReceiverCity());
        order.setReceiverCityCode(origin.getReceiverCityCode());
        order.setReceiverDistrict(origin.getReceiverDistrict());
        order.setReceiverDistrictCode(origin.getReceiverDistrictCode());
        order.setReceiverTown(origin.getReceiverTown());
        order.setReceiverTownCode(origin.getReceiverTownCode());
        order.setReceiverDetail(origin.getReceiverDetail());

        OrderService.OrderDTO created = orderService.upsert(OrderService.UpsertReq.builder()
                .order(order)
                .items(items)
                .scene(context.getAction().getDesc())
                .operator(context.getOperator())
                .build()).getOrder();

        recordLog(created, OrderLog.Action.CREATE, null, created.getStatus(),
                "由订单[" + origin.getOrderNo() + "]生成换货单", context.getOperator());
        log.info("换货建单: originOrderNo={}, exchangeOrderNo={}", origin.getOrderNo(), created.getOrderNo());
        return ProcessResult.success(created);
    }

    /** 同款换货：直接沿用原订单明细快照。 */
    private List<OrderItem> copyFromOrigin(OrderService.OrderDTO origin) {
        List<OrderItem> source = Optional.ofNullable(origin.getItems()).orElse(List.of());
        return source.stream()
                .map(e -> OrderItem.builder()
                        .skuId(e.getSkuId())
                        .spuId(e.getSpuId())
                        .productName(e.getProductName())
                        .skuCode(e.getSkuCode())
                        .image(e.getImage())
                        .spec(e.getSpec())
                        .price(e.getPrice())
                        .quantity(e.getQuantity())
                        .itemType(e.getItemType())
                        .deliverCode(e.getDeliverCode())
                        .deliveryType(e.getDeliveryType())
                        .build())
                .collect(Collectors.toList());
    }

    /** 异款换货：按 skuId 合并数量，一次 IN 回查可用 SKU 取当前快照。 */
    private List<OrderItem> snapshotBySku(List<Param.Item> reqItems, SpuSku.DeliveryType physicalDefault) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        Map<Long, String> remarks = new LinkedHashMap<>();
        reqItems.forEach(e -> {
            Zssert.checkNonNull(e, "换货商品不能为空");
            Zssert.checkNonNull(e.getSkuId(), "换货商品SKU不能为空");
            Zssert.check(e.getQuantity() != null && e.getQuantity() > 0,
                    ResultCode.INVALID_PARAMS, "换货数量必须大于 0");
            quantities.merge(e.getSkuId(), e.getQuantity(), Integer::sum);
            Optional.ofNullable(e.getRemark()).ifPresent(r -> remarks.putIfAbsent(e.getSkuId(), r));
        });
        Map<Long, SpuSku> skus = skuService.list(SpuSkuService.ListReq.builder()
                        .ids(quantities.keySet())
                        .status(EnableEnum.ENABLE)
                        .limitSize(quantities.size())
                        .build())
                .stream().collect(Collectors.toMap(SpuSku::getId, e -> e, (a, b) -> a));
        return quantities.entrySet().stream()
                .map(e -> {
                    SpuSku sku = Optional.ofNullable(skus.get(e.getKey()))
                            .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                                    "商品[{}]不存在或已下架", e.getKey()));
                    Zssert.checkNonNull(sku.getPrice(), ResultCode.INVALID_PARAMS,
                            "商品[{}]未设置售价", sku.getMdSkuName());
                    SpuSku.ProductType itemType = sku.getType() != null
                            ? sku.getType() : SpuSku.ProductType.PHYSICAL;
                    return OrderItem.builder()
                            .skuId(sku.getId())
                            .spuId(sku.getSpuId())
                            .productName(sku.getMdSkuName())
                            .skuCode(sku.getMdSkuCode())
                            .image(sku.getMdSkuImage())
                            .price(sku.getPrice())
                            .quantity(e.getValue())
                            .remark(remarks.get(e.getKey()))
                            .itemType(itemType)
                            .deliverCode(Optional.ofNullable(sku.getDeliverCode()).orElse(""))
                            .deliveryType(itemType.isVirtual()
                                    ? SpuSku.DeliveryType.VIRTUAL : physicalDefault)
                            .build();
                })
                .collect(Collectors.toList());
    }

    /** 换货建单参数：只描述「换成什么」，其它全部取自原订单。 */
    @Data
    public static class Param {
        private List<Item> items;
        private Boolean free;
        private String remark;

        @Data
        public static class Item {
            private Long skuId;
            private Integer quantity;
            private String remark;
        }
    }
}
