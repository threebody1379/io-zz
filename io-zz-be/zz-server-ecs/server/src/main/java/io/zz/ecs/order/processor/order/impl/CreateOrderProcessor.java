package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.goods.service.SpuSkuService;
import io.zz.member.MemberApi;
import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.entity.MerchantStore;
import io.zz.ecs.merchant.service.MerchantService;
import io.zz.ecs.merchant.service.MerchantStoreService;
import io.zz.ecs.cart.service.CartItemService;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.order.AbstractOrderProcessor;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.enums.Currency;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 下单：会员选购商品 → 生成待支付订单。
 * <p>
 * 只做「下单语义」的校验与快照组装（会员 / 商户 / 门店 / SKU / 收货地址全部回查库中数据），
 * 金额口径、单号、初始状态、落库与事件统一交给 {@link OrderService#upsert}，避免两条写入口径不一致。
 * <p>
 * 一商户多门店：商户是归属 / 结算主体，门店是履约主体；下单必须指定门店且门店归属该商户、未被停用，
 * 订单同时落 {@code merchant_id} 与 {@code store_id}，线下支付由支付侧按门店ID回查门店编码。
 * <p>
 * 快照原则：商品（名称 / 编码 / 图片 / 单价）与收货地址（收货人 / 电话 / 省市区 / 详址）全部按下单时刻
 * 的库中数据复制，商品改价、地址修改都不影响历史订单；订单表不存商品信息与收货地址来源ID。
 * 金额原则：运费、优惠、应付金额只由后端计算，请求里不接受金额字段。
 * 履约原则：行级 {@code deliveryType} 是权威口径，虚拟商品恒 VIRTUAL，实物行按 SKU 可用履约方式
 * （{@code SpuSku.deliveryMethods} 显式声明，未声明则取 {@code SpuSku.ProductType} 的可用集合）校验与选取（可按行覆盖）；
 * 订单不再提供整单履约方式，实物行未指定时按「有收货地址→EXPRESS，否则 PICKUP」再按 SKU 优先级推导。
 * 同一订单允许混合履约但不拆单，仍是一笔应付。
 * 交付编码口径：{@code deliver_code} 的编码域由行履约方式决定 —— VIRTUAL 为权益规则编码（SKU 快照），
 * EXPRESS 为物流供应商类型 name（对齐 {@code tms_supplier.type}，下单可按行指定；未指定时留空，
 * 由 {@link OrderService#upsert} 按「启用且适配器已装配」的供应商档案解析），其余为空串。
 */
@Slf4j
@Component("orderCreateOrderProcessor")
public class CreateOrderProcessor extends AbstractOrderProcessor {

    /** 待支付超时时间（分钟）：到点由关单任务置 CLOSED，对齐 pay_order.expire_time */
    private static final long PAY_EXPIRE_MINUTES = 30;

    /**
     * 解析实物行的履约方式：虚拟商品恒 VIRTUAL（调用方已短路处理）；实物行按 SKU 可用履约方式校验 / 选取。
     *
     * @param sku            SKU（含 deliveryMethods 声明；空则按 SpuSku.ProductType 的可用集合缺省）
     * @param rowOverride    行级覆盖的履约方式（可空）
     * @param addressDefault 有收货地址缺省 EXPRESS，否则 PICKUP
     */
    private SpuSku.DeliveryType resolveDeliveryType(SpuSku sku, SpuSku.DeliveryType rowOverride,
                                                   SpuSku.DeliveryType addressDefault) {
        // EnumSet 按 DeliveryType 声明顺序迭代，即缺省优先级 EXPRESS > PICKUP > VERIFY > VIRTUAL
        Set<SpuSku.DeliveryType> available = sku.resolveAvailableDeliveryTypes();

        if (rowOverride != null && rowOverride != SpuSku.DeliveryType.VIRTUAL) {
            Zssert.check(available.contains(rowOverride),
                    ResultCode.INVALID_PARAMS,
                    "商品[{}]不支持履约方式[{}]，可选：{}", sku.getMdSkuName(), rowOverride, available);
            return rowOverride;
        }
        // 未指定行级覆盖：优先地址缺省，否则取可用集合内最优先项
        if (available.contains(addressDefault)) {
            return addressDefault;
        }
        return available.iterator().next();
    }

    private final SpuSkuService skuService;
    private final MerchantService merchantService;
    private final MerchantStoreService merchantStoreService;
    private final MemberApi memberApi;
    private final CartItemService cartItemService;

    public CreateOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                                SpuSkuService skuService, MerchantService merchantService,
                                MerchantStoreService merchantStoreService, MemberApi memberApi,
                                CartItemService cartItemService) {
        super(orderService, orderLogService);
        this.skuService = skuService;
        this.merchantService = merchantService;
        this.merchantStoreService = merchantStoreService;
        this.memberApi = memberApi;
        this.cartItemService = cartItemService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);

        // 购物车下单：从购物车解析商品（仅已勾选项），下单成功后清空对应项；传 cartItemIds 时忽略 items
        List<Long> checkedOutCartItemIds = null;
        if (!CollectionUtils.isEmpty(param.getCartItemIds())) {
            List<CartItemService.CartItemDTO> cartItems = cartItemService.list(CartItemService.ListReq.builder()
                            .ids(new HashSet<>(param.getCartItemIds()))
                            .memberId(param.getMemberId())
                            .storeId(param.getStoreId())
                            .selected(true)
                            .limitSize(param.getCartItemIds().size())
                            .build());
            Zssert.check(cartItems.size() == param.getCartItemIds().size(),
                    ResultCode.INVALID_PARAMS, "购物车项不存在、未勾选或不属于当前会员/门店");
            param.setItems(cartItems.stream().map(ci -> {
                Param.Item it = new Param.Item();
                it.setSkuId(ci.getSkuId());
                it.setQuantity(ci.getQuantity());
                it.setDeliveryType(ci.getDeliveryType());
                it.setSupplierType(ci.getSupplierType());
                it.setRemark(ci.getRemark());
                return it;
            }).collect(Collectors.toList()));
            checkedOutCartItemIds = param.getCartItemIds();
        }

        Zssert.checkNonNull(param.getMemberId(), "会员不能为空");
        Zssert.checkNonNull(param.getMerchantId(), "商户不能为空");
        Zssert.checkNonNull(param.getStoreId(), "门店不能为空");
        Zssert.checkNotEmpty(param.getItems(), "下单商品不能为空");

        // 商户：必须存在且未停用；订单归属组织随商户带入（数据隔离口径一致）
        Merchant merchant = merchantService.list(MerchantService.ListReq.builder()
                        .id(param.getMerchantId())
                        .build())
                .stream().findFirst().orElse(null);
        Zssert.checkNonNull(merchant, ResultCode.ENTITY_NOT_FOUND, "商户不存在");
        Zssert.check(!Objects.equals(EnableEnum.DISABLE, merchant.getStatus()),
                ResultCode.INVALID_PARAMS, "商户[{}]已停用", merchant.getName());

        // 门店：必须存在、属于该商户且未停用；线下支付门店号按门店档案回查
        MerchantStore store = merchantStoreService.list(MerchantStoreService.ListReq.builder()
                        .id(param.getStoreId())
                        .build())
                .stream().findFirst().orElse(null);
        Zssert.checkNonNull(store, ResultCode.ENTITY_NOT_FOUND, "门店不存在");
        Zssert.check(Objects.equals(store.getMerchantId(), merchant.getId()),
                ResultCode.INVALID_PARAMS, "门店[{}]不属于商户[{}]", store.getName(), merchant.getName());
        Zssert.check(!Objects.equals(EnableEnum.DISABLE, store.getStatus()),
                ResultCode.INVALID_PARAMS, "门店[{}]已停用", store.getName());

        // 同一 SKU 多行合并数量：明细不允许出现重复行，备注 / 履约方式 / 承运商类型取首行
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        Map<Long, String> remarks = new LinkedHashMap<>();
        Map<Long, SpuSku.DeliveryType> deliveryTypes = new LinkedHashMap<>();
        Map<Long, LogisticsSupplier.Type> supplierTypes = new LinkedHashMap<>();
        param.getItems().forEach(e -> {
            Zssert.checkNonNull(e, "下单商品不能为空");
            Zssert.checkNonNull(e.getSkuId(), "商品SKU不能为空");
            Zssert.check(e.getQuantity() != null && e.getQuantity() > 0,
                    ResultCode.INVALID_PARAMS, "商品数量必须大于 0");
            quantities.merge(e.getSkuId(), e.getQuantity(), Integer::sum);
            Optional.ofNullable(e.getRemark()).ifPresent(r -> remarks.putIfAbsent(e.getSkuId(), r));
            Optional.ofNullable(e.getDeliveryType())
                    .ifPresent(t -> deliveryTypes.putIfAbsent(e.getSkuId(), t));
            Optional.ofNullable(e.getSupplierType())
                    .ifPresent(t -> supplierTypes.putIfAbsent(e.getSkuId(), t));
        });

        // 商品快照：一次 IN 批量回查，名称 / 编码 / 图片 / 单价以库中数据为准
        Map<Long, SpuSku> skus = skuService.list(SpuSkuService.ListReq.builder()
                        .ids(quantities.keySet())
                        .status(EnableEnum.ENABLE)
                        .limitSize(quantities.size())
                        .build())
                .stream().collect(Collectors.toMap(SpuSku::getId, e -> e, (a, b) -> a));

        List<OrderItem> items = quantities.entrySet().stream()
                .map(e -> {
                    SpuSku sku = Optional.ofNullable(skus.get(e.getKey()))
                            .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                                    "商品[{}]不存在或已下架", e.getKey()));
                    Zssert.checkNonNull(sku.getPrice(), ResultCode.INVALID_PARAMS,
                            "商品[{}]未设置售价", sku.getMdSkuName());
                    return OrderItem.builder()
                            .skuId(sku.getId())
                            .spuId(sku.getSpuId())
                            .productName(sku.getMdSkuName())
                            .skuCode(sku.getMdSkuCode())
                            .image(sku.getMdSkuImage())
                            .price(sku.getPrice())
                            .quantity(e.getValue())
                            .remark(remarks.get(e.getKey()))
                            .itemType(sku.getType() != null ? sku.getType() : SpuSku.ProductType.PHYSICAL)
                            // 虚拟交付物编码随商品快照，履约发放以此为准；EXPRESS 行在下方按承运商类型覆盖
                            .deliverCode(Optional.ofNullable(sku.getDeliverCode()).orElse(""))
                            .build();
                })
                .collect(Collectors.toList());

        // 收货地址：只认本人名下可用地址，订单只落快照（不存来源ID）
        MemberApi.AddressVO address = Optional.ofNullable(param.getReceiverAddressId())
                .map(id -> memberApi.listAddresses(MemberApi.AddressListReq.builder()
                                .id(id)
                                .memberId(param.getMemberId())
                                .status(EnableEnum.ENABLE)
                                .limitSize(1)
                                .build())
                        .stream().findFirst()
                        .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("收货地址不存在或已停用")))
                .orElse(null);

        // 实物行履约方式：由 SKU 声明的可用履约方式（deliveryMethods）校验 / 选取，取代原「按商品类型硬推导」；
        // 权益商品恒 VIRTUAL；实物行未指定时按「有地址→EXPRESS，否则 PICKUP」再按 SKU 优先级推导
        SpuSku.DeliveryType addressDefault = address != null
                ? SpuSku.DeliveryType.EXPRESS : SpuSku.DeliveryType.PICKUP;
        items.forEach(item -> {
            if (item.getItemType() != null && item.getItemType().isVirtual()) {
                item.setDeliveryType(item.getItemType().defaultDeliveryType());
                return;
            }
            SpuSku sku = skus.get(item.getSkuId());
            SpuSku.DeliveryType rowType = resolveDeliveryType(sku,
                    deliveryTypes.get(item.getSkuId()), addressDefault);
            item.setDeliveryType(rowType);
            // 快递行的 deliver_code 记录承运商类型 name，履约建单时据此查 tms_supplier.type；
            // 自提 / 核销行无交付编码；虚拟行在上面的分支保留 SKU 的权益规则编码快照
            if (rowType == SpuSku.DeliveryType.EXPRESS) {
                // 未指定承运商时留空，由 OrderService.upsert 统一解析默认档案，避免硬编码 SF 指向停用档案
                item.setDeliverCode(Optional.ofNullable(supplierTypes.get(item.getSkuId()))
                        .map(LogisticsSupplier.Type::name).orElse(null));
            } else {
                item.setDeliverCode("");
            }
        });
        // 地址校验按行：只要有一行快递发货，整单就必须有收货地址快照
        Zssert.check(items.stream().noneMatch(e -> e.getDeliveryType() == SpuSku.DeliveryType.EXPRESS)
                        || address != null,
                ResultCode.INVALID_PARAMS, "快递发货必须选择收货地址");

        LocalDateTime now = LocalDateTime.now();
        Order order = Order.builder()
                .merchantId(merchant.getId())
                .storeId(store.getId())
                .memberId(param.getMemberId())
                .sourcePlatform(Order.Platform.SELF)
                .tradeScene(Order.TradeScene.ONLINE)
                .currency(Currency.CNY)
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
        log.info("会员下单成功: memberId={}, merchantId={}, storeId={}, orderNo={}, payAmount={}",
                param.getMemberId(), param.getMerchantId(), param.getStoreId(),
                Optional.ofNullable(created).map(Order::getOrderNo).orElse(null),
                Optional.ofNullable(created).map(Order::getPayAmount).orElse(null));

        // 购物车下单：清空已结算的购物车项（与下单同事务，下单失败整体回滚）
        if (checkedOutCartItemIds != null) {
            cartItemService.clear(CartItemService.ClearReq.builder()
                    .memberId(param.getMemberId())
                    .ids(checkedOutCartItemIds)
                    .operator(context.getOperator())
                    .build());
        }
        return ProcessResult.success(created);
    }

    /**
     * 运费：暂未接入运费规则（按商户 / 收货地区 / 件数计价），统一 0 元。
     * 金额只允许后端计算，前端不得传运费；后续接入规则时只对 EXPRESS 行计价，
     * VIRTUAL / PICKUP / VERIFY 行不计运费，结果仍汇总到主表 {@code freight_amount}。
     */
    private BigDecimal calculateFreight() {
        return BigDecimal.ZERO;
    }

    /**
     * 下单参数：只描述「买什么、在哪个门店、怎么交付、用哪个承运商、送到哪」，不接收任何金额字段。
     */
    @Data
    public static class Param {
        /** 会员ID（member.id） */
        private Long memberId;
        /** 商户ID（merchant.id） */
        private Long merchantId;
        /** 门店ID（merchant_store.id，必填且必须归属该商户） */
        private Long storeId;
        /** 收货地址ID（member_address.id，只用于取快照；填了按快递发货，不填按门店自提） */
        private Long receiverAddressId;
        /** 买家留言 */
        private String buyerRemark;
        /** 下单商品（只传 skuId + quantity，同一 SKU 多行自动合并） */
        private List<Item> items;
        /** 购物车项ID集合：传此字段时从购物车解析商品（下单成功后清空对应项），忽略 items */
        private List<Long> cartItemIds;

        @Data
        public static class Item {
            /** 商品SKU ID（goods_sku.id） */
            private Long skuId;
            /** 购买数量 */
            private Integer quantity;
            /** 本行履约方式（可选；虚拟商品恒 VIRTUAL，实物行不允许 VIRTUAL） */
            private SpuSku.DeliveryType deliveryType;
            /** 快递行指定的物流供应商类型（可选；未指定时按启用且已装配的供应商档案解析；仅 deliveryType=EXPRESS 时生效） */
            private LogisticsSupplier.Type supplierType;
            /** 行备注 */
            private String remark;
        }
    }
}
