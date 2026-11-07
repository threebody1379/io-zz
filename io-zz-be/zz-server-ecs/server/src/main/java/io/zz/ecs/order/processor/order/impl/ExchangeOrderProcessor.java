package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.goods.service.SkuService;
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
 * 换货建单：由原订单生成一张「换货单」（新订单，订单类型由换货明细的商品类型派生）。
 * <p>
 * 本期只负责「创建换货单」：会员 / 商户 / 收货信息沿用原订单快照，
 * 行履约方式同款换货沿用原行、异款换货按新商品类型推导，主表履约方式由 upsert 从行聚合；
 * 商品按请求指定（异款换货，回查 SKU 快照）或沿用原订单明细（同款换货）。
 * <p>
 * 售后换货（{@code free=true}）生成 0 元免支付单：明细金额置 0、不设支付超时，
 * 单号由 {@code aftersale.exchange.ExchangeAfterSaleFlow} 回写售后单 {@code exchangeOrderNo}，
 * 待确认收到退货后由 EXCHANGE_SEND 确认「已支付」并触发履约发出新货。
 * 审核 → 待寄回 → 已寄回 → 换货发货 → 完成的流转在售后动作层，不在本动作内。
 */
@Slf4j
@Component
public class ExchangeOrderProcessor extends AbstractOrderProcessor {

    /** 待支付超时时间（分钟）：普通换货建单沿用原订单规则；免支付换货单不设超时 */
    private static final long PAY_EXPIRE_MINUTES = 30;

    private final SkuService skuService;

    public ExchangeOrderProcessor(OrderService orderService, OrderLogService orderLogService, SkuService skuService) {
        super(orderService, orderLogService);
        this.skuService = skuService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderService.OrderDTO origin = context.requireOrder();
        Param param = context.params(Param.class);

        // 异款换货的新行沿用原订单的实体交付方式；权益商品（虚拟交付）恒 VIRTUAL。
        // 主表 deliveryType 已移除，改为从原订单明细取首个实物行的履约方式，缺省 PICKUP
        Sku.DeliveryType physicalDefault = Optional.ofNullable(origin.getItems()).orElse(List.of()).stream()
                .filter(i -> i.getItemType() == null || !i.getItemType().isVirtual())
                .map(OrderItem::getDeliveryType)
                .filter(e -> e != null)
                .findFirst()
                .orElse(Sku.DeliveryType.PICKUP);
        // 换货商品：指定明细（异款换货）优先，未指定则沿用原订单明细（同款换货）
        List<OrderItem> items = Optional.ofNullable(param.getItems()).filter(e -> !e.isEmpty())
                .map(reqItems -> snapshotBySku(reqItems, physicalDefault))
                .orElseGet(() -> copyFromOrigin(origin));
        Zssert.check(!items.isEmpty(), ResultCode.INVALID_PARAMS, "换货商品不能为空");
        boolean free = Boolean.TRUE.equals(param.getFree());
        if (free) {
            // 售后换货由原订单承担货款：新单 0 元、不走支付，金额由 OrderServiceImpl#upsert 按明细重算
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
        // 收货信息沿用原订单快照（换货默认寄回同一地址）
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

        // 落库：单号 / 初始状态 / 明细小计 / 应付金额与 ORDER_UPSERTED 事件都由 upsert 统一处理
        OrderService.OrderDTO created = orderService.upsert(OrderService.UpsertReq.builder()
                .order(order)
                .items(items)
                .scene(context.getAction().getDesc())
                .operator(context.getOperator())
                .build()).getOrder();

        recordLog(created, OrderLog.Action.CREATE, null, created.getStatus(),
                "由订单[" + origin.getOrderNo() + "]生成换货单", context.getOperator());
        log.info("换货建单: originOrderNo={}, exchangeOrderNo={}",
                origin.getOrderNo(), created.getOrderNo());
        return ProcessResult.success(created);
    }

    /**
     * 同款换货：直接沿用原订单明细快照（商品信息 / 单价 / 数量）。
     */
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

    /**
     * 异款换货：按 skuId 合并数量，一次 IN 回查可用 SKU 取当前快照（名称 / 编码 / 图片 / 单价）。
     * 新行履约方式按商品类型推导：权益商品 VIRTUAL，实物沿用原订单的实体交付方式。
     */
    private List<OrderItem> snapshotBySku(List<Param.Item> reqItems, Sku.DeliveryType physicalDefault) {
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
        Map<Long, Sku> skus = skuService.list(SkuService.ListReq.builder()
                        .ids(quantities.keySet())
                        .status(EnableEnum.ENABLE)
                        .limitSize(quantities.size())
                        .build())
                .stream().collect(Collectors.toMap(Sku::getId, e -> e, (a, b) -> a));
        return quantities.entrySet().stream()
                .map(e -> {
                    Sku sku = Optional.ofNullable(skus.get(e.getKey()))
                            .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                                    "商品[{}]不存在或已下架", e.getKey()));
                    Zssert.checkNonNull(sku.getPrice(), ResultCode.INVALID_PARAMS,
                            "商品[{}]未设置售价", sku.getName());
                    Sku.ProductType itemType = sku.getType() != null
                            ? sku.getType() : Sku.ProductType.PHYSICAL;
                    return OrderItem.builder()
                            .skuId(sku.getId())
                            .spuId(sku.getSpuId())
                            .productName(sku.getName())
                            .skuCode(sku.getCode())
                            .image(sku.getImage())
                            .price(sku.getPrice())
                            .quantity(e.getValue())
                            .remark(remarks.get(e.getKey()))
                            .itemType(itemType)
                            .deliverCode(Optional.ofNullable(sku.getDeliverCode()).orElse(""))
                            .deliveryType(itemType.isVirtual()
                                    ? Sku.DeliveryType.VIRTUAL : physicalDefault)
                            .build();
                })
                .collect(Collectors.toList());
    }

    /**
     * 换货参数：只描述「换成什么」，其它（会员 / 商户 / 收货）全部取自原订单。
     */
    @Data
    public static class Param {
        /** 换货商品（异款换货）；为空则沿用原订单明细（同款换货） */
        private List<Item> items;
        /** 是否免支付（售后换货）：明细按 0 元生成、不设支付超时，由售后动作确认发货 */
        private Boolean free;
        /** 买家留言 */
        private String remark;

        @Data
        public static class Item {
            /** 换货商品 SKU ID（goods_sku.id） */
            private Long skuId;
            /** 换货数量 */
            private Integer quantity;
            /** 行备注 */
            private String remark;
        }
    }
}
