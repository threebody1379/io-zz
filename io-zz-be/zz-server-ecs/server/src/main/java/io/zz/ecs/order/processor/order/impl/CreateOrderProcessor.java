package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.goods.service.SkuService;
import io.zz.ecs.member.core.entity.MemberAddress;
import io.zz.ecs.member.core.service.MemberAddressService;
import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.service.MerchantService;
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
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 下单：会员选购商品 → 生成待支付订单。
 * <p>
 * 只做「下单语义」的校验与快照组装（会员 / 商户 / SKU / 收货地址全部回查库中数据），
 * 金额口径、单号、初始状态、落库与事件统一交给 {@link OrderService#upsert}，避免两条写入口径不一致。
 * <p>
 * 快照原则：商品（名称 / 编码 / 图片 / 单价）与收货地址（收货人 / 电话 / 省市区 / 详址）全部按下单时刻
 * 的库中数据复制，商品改价、地址修改都不影响历史订单；订单表不存商品信息与收货地址来源ID。
 * 金额原则：运费、优惠、应付金额只由后端计算，请求里不接受金额字段。
 */
@Slf4j
@Component
public class CreateOrderProcessor extends AbstractOrderProcessor {

    /** 待支付超时时间（分钟）：到点由关单任务置 CLOSED，对齐 pay_order.expire_time */
    private static final long PAY_EXPIRE_MINUTES = 30;

    private final SkuService skuService;
    private final MerchantService merchantService;
    private final MemberAddressService memberAddressService;

    public CreateOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                                SkuService skuService, MerchantService merchantService,
                                MemberAddressService memberAddressService) {
        super(orderService, orderLogService);
        this.skuService = skuService;
        this.merchantService = merchantService;
        this.memberAddressService = memberAddressService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);

        Zssert.checkNonNull(param.getMemberId(), "会员不能为空");
        Zssert.checkNonNull(param.getMerchantId(), "商户不能为空");
        Zssert.checkNotEmpty(param.getItems(), "下单商品不能为空");

        // 商户：必须存在且未停用；订单归属组织随商户带入（数据隔离口径一致）
        Merchant merchant = merchantService.list(MerchantService.ListReq.builder()
                        .id(param.getMerchantId())
                        .build())
                .stream().findFirst().orElse(null);
        Zssert.checkNonNull(merchant, ResultCode.ENTITY_NOT_FOUND, "商户不存在");
        Zssert.check(!Objects.equals(EnableEnum.DISABLE, merchant.getStatus()),
                ResultCode.INVALID_PARAMS, "商户[{}]已停用", merchant.getName());

        // 同一 SKU 多行合并数量：明细不允许出现重复行，备注取首行
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        Map<Long, String> remarks = new LinkedHashMap<>();
        param.getItems().forEach(e -> {
            Zssert.checkNonNull(e, "下单商品不能为空");
            Zssert.checkNonNull(e.getSkuId(), "商品SKU不能为空");
            Zssert.check(e.getQuantity() != null && e.getQuantity() > 0,
                    ResultCode.INVALID_PARAMS, "商品数量必须大于 0");
            quantities.merge(e.getSkuId(), e.getQuantity(), Integer::sum);
            Optional.ofNullable(e.getRemark()).ifPresent(r -> remarks.putIfAbsent(e.getSkuId(), r));
        });

        // 商品快照：一次 IN 批量回查，名称 / 编码 / 图片 / 单价以库中数据为准
        Map<Long, Sku> skus = skuService.list(SkuService.ListReq.builder()
                        .ids(quantities.keySet())
                        .status(EnableEnum.ENABLE)
                        .limitSize(quantities.size())
                        .build())
                .stream().collect(Collectors.toMap(Sku::getId, e -> e, (a, b) -> a));

        List<OrderItem> items = quantities.entrySet().stream()
                .map(e -> {
                    Sku sku = Optional.ofNullable(skus.get(e.getKey()))
                            .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                                    "商品[{}]不存在或已下架", e.getKey()));
                    Zssert.checkNonNull(sku.getPrice(), ResultCode.INVALID_PARAMS,
                            "商品[{}]未设置售价", sku.getName());
                    return OrderItem.builder()
                            .skuId(sku.getId())
                            .spuId(sku.getSpuId())
                            .productName(sku.getName())
                            .skuCode(sku.getCode())
                            .image(sku.getImage())
                            .price(sku.getPrice())
                            .quantity(e.getValue())
                            .remark(remarks.get(e.getKey()))
                            .build();
                })
                .collect(Collectors.toList());

        // 收货地址：只认本人名下可用地址，订单只落快照（不存来源ID）
        MemberAddress address = Optional.ofNullable(param.getReceiverAddressId())
                .map(id -> memberAddressService.list(MemberAddressService.ListReq.builder()
                                .id(id)
                                .memberId(param.getMemberId())
                                .status(EnableEnum.ENABLE)
                                .build())
                        .stream().findFirst()
                        .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("收货地址不存在或已停用")))
                .orElse(null);

        Order.DeliveryType deliveryType = Objects.requireNonNullElse(param.getDeliveryType(),
                address != null ? Order.DeliveryType.EXPRESS : Order.DeliveryType.PICKUP);
        Zssert.check(deliveryType != Order.DeliveryType.EXPRESS || address != null,
                ResultCode.INVALID_PARAMS, "快递发货必须选择收货地址");

        LocalDateTime now = LocalDateTime.now();
        Order order = Order.builder()
                .merchantId(merchant.getId())
                .memberId(param.getMemberId())
                .orderType(Objects.requireNonNullElse(param.getOrderType(), Order.OrderType.PHYSICAL))
                .sourcePlatform(Order.Platform.SELF)
                .sourceChannel(Objects.requireNonNullElse(param.getSourceChannel(), Order.SourceChannel.OTHER))
                .tradeScene(Order.TradeScene.ONLINE)
                .deliveryType(deliveryType)
                .currency(Order.Currency.CNY)
                .itemCount(items.size())
                .totalQuantity(items.stream().mapToInt(OrderItem::getQuantity).sum())
                .freightAmount(calculateFreight())
                .buyerRemark(param.getBuyerRemark())
                .orgId(merchant.getOrgId())
                .orgName(merchant.getOrgName())
                .orderTime(now)
                .expireTime(now.plusMinutes(PAY_EXPIRE_MINUTES))
                .build();
        if (address != null) {
            order.setReceiverName(address.getReceiverName());
            order.setReceiverPhone(address.getReceiverPhone());
            order.setReceiverProvince(address.getProvince());
            order.setReceiverProvinceCode(address.getProvinceCode());
            order.setReceiverCity(address.getCity());
            order.setReceiverCityCode(address.getCityCode());
            order.setReceiverDistrict(address.getDistrict());
            order.setReceiverDistrictCode(address.getDistrictCode());
            order.setReceiverTown(address.getTown());
            order.setReceiverTownCode(address.getTownCode());
            order.setReceiverDetail(address.getDetail());
        }

        // 落库：单号 / 初始状态 / 明细小计 / 应付金额与 ORDER_UPSERTED 事件都由 upsert 统一处理
        OrderService.UpsertDTO upserted = orderService.upsert(OrderService.UpsertReq.builder()
                .order(order)
                .items(items)
                .scene(context.getAction().getDesc())
                .operator(context.getOperator())
                .build());

        OrderService.OrderDTO created = upserted.getOrder();
        // 下单留痕：fromStatus 为空（订单由此动作产生），toStatus 即建单后的初始状态
        recordLog(created, OrderLog.Action.CREATE, null, created.getStatus(),
                "会员下单成功，应付 " + Optional.ofNullable(created.getPayAmount())
                        .orElse(BigDecimal.ZERO).toPlainString()
                        + " 元，共 " + Optional.ofNullable(created.getTotalQuantity()).orElse(0) + " 件商品",
                context.getOperator());
        log.info("会员下单成功: memberId={}, merchantId={}, orderNo={}, payAmount={}",
                param.getMemberId(), param.getMerchantId(),
                Optional.ofNullable(created).map(Order::getOrderNo).orElse(null),
                Optional.ofNullable(created).map(Order::getPayAmount).orElse(null));
        return ProcessResult.success(created);
    }

    /**
     * 运费：暂未接入运费规则（按商户 / 收货地区 / 件数计价），统一 0 元。
     * 金额只允许后端计算，前端不得传运费；后续接入规则时在此扩展。
     */
    private BigDecimal calculateFreight() {
        return BigDecimal.ZERO;
    }

    /**
     * 下单参数：只描述「买什么、送到哪」，不接收任何金额字段。
     */
    @Data
    public static class Param {
        /** 会员ID（member.id） */
        private Long memberId;
        /** 商户ID（merchant.id） */
        private Long merchantId;
        /** 下单入口，缺省 OTHER */
        private Order.SourceChannel sourceChannel;
        /** 订单类型，缺省 PHYSICAL（实物商品） */
        private Order.OrderType orderType;
        /** 履约方式：传了收货地址缺省 EXPRESS，未传缺省 PICKUP */
        private Order.DeliveryType deliveryType;
        /** 收货地址ID（member_address.id，只用于取快照） */
        private Long receiverAddressId;
        /** 买家留言 */
        private String buyerRemark;
        /** 下单商品（只传 skuId + quantity，同一 SKU 多行自动合并） */
        private List<Item> items;

        @Data
        public static class Item {
            /** 商品SKU ID（goods_sku.id） */
            private Long skuId;
            /** 购买数量 */
            private Integer quantity;
            /** 行备注 */
            private String remark;
        }
    }
}
