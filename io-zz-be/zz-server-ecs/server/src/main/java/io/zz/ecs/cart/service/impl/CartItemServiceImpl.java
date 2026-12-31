package io.zz.ecs.cart.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.cart.dao.CartItemMapper;
import io.zz.ecs.cart.entity.CartItem;
import io.zz.ecs.cart.event.inner.CartItemEventCode;
import io.zz.ecs.cart.event.inner.payload.CartItemUpsertedPayload;
import io.zz.ecs.cart.service.BeanConverter;
import io.zz.ecs.cart.service.CartItemService;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.goods.service.SpuSkuService;
import io.zz.member.MemberApi;
import io.zz.ecs.tms.service.LogisticsSupplierService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.isolation.TenantDataIsolation;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 购物车：会员按门店聚合的选购暂存，是下单的唯一来源。
 * <p>
 * 下单消费购物车：order 的 CREATE 动作传 cartItemIds，后端从购物车解析商品并生成订单，成功后清空对应项。
 * 预结算（{@link #settle}）与下单复用同一套计算（SKU 快照 + 按 SKU 可用履约方式解析行履约类型 +
 * 运费占位 0 + 优惠透传），保证「结算预览」与「实际下单」口径一致。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CartItemServiceImpl extends ServiceImpl<CartItemMapper, CartItem> implements CartItemService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final SpuSkuService skuService;
    private final MemberApi memberApi;
    /** 预结算快递行按启用且适配器已装配的供应商档案解析默认承运商 */
    private final LogisticsSupplierService logisticsSupplierService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        CartItem item = req.getCartItem();
        Zssert.checkNonNull(item, "购物车项不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(item.getMemberId(), "会员不能为空");
        Zssert.checkNonNull(item.getStoreId(), "门店不能为空");
        Zssert.checkNonNull(item.getSkuId(), "商品SKU不能为空");
        // tenant_id 必须与查询时的租户条件同源：TenantInterceptor 从 DataIsolationContext 取值，
        // 不能用门店ID（门店与租户并非同一维度），否则插入的行会被租户条件过滤掉，回查失败。
        Long tenantId = DataIsolationContext.getTenantOpt()
                .map(TenantDataIsolation::getTenantId)
                .orElseGet(req.getOperator()::getTenantId);
        Zssert.checkNonNull(tenantId, "租户不能为空");
        Zssert.check(item.getQuantity() != null && item.getQuantity() > 0,
                ResultCode.INVALID_PARAMS, "购买数量必须大于 0");

        // 加购前校验商品存在且在售，避免购物车沉淀无效商品
        if (item.getId() == null) {
            List<SpuSkuService.SpuSkuDTO> skus = skuService.list(SpuSkuService.ListReq.builder()
                    .ids(Set.of(item.getSkuId()))
                    .status(EnableEnum.ENABLE)
                    .limitSize(1)
                    .build());
            Zssert.check(!skus.isEmpty(), ResultCode.INVALID_PARAMS, "商品[{}]不存在或已下架", item.getSkuId());
        }

        boolean isChanged;
        Long savedId;
        if (item.getId() == null) {
            // 去重：同一（会员,门店,商品SKU,履约方式覆盖）合并数量，否则新增一行
            CartItem exist = findExisting(item);
            if (exist != null) {
                CartItem updated = CartItem.builder()
                        .id(exist.getId())
                        .quantity(exist.getQuantity() + item.getQuantity())
                        .modifier(req.getOperator().getOperatorName())
                        .modifierId(req.getOperator().getOperatorId())
                        .build();
                updateById(updated);
                isChanged = true;
                savedId = exist.getId();
            } else {
                CartItem toInsert = item.toBuilder()
                        .tenantId(tenantId)
                        .feature(BitMask.enableBits(0L, CartItem.Feature.SELECTED))
                        .creator(req.getOperator().getOperatorName())
                        .creatorId(req.getOperator().getOperatorId())
                        .modifier(req.getOperator().getOperatorName())
                        .modifierId(req.getOperator().getOperatorId())
                        .build();
                save(toInsert);
                isChanged = true;
                savedId = toInsert.getId();
            }
        } else {
            CartItem exist = getById(item.getId());
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "购物车项不存在");
            Zssert.check(Objects.equals(exist.getMemberId(), item.getMemberId()),
                    ResultCode.INVALID_PARAMS, "会员不能修改");
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(item, "id");
            CartItem updated = item.toBuilder()
                    .modifier(req.getOperator().getOperatorName())
                    .modifierId(req.getOperator().getOperatorId())
                    .build();
            isChanged = nonNullContent && updateById(updated);
            savedId = item.getId();
        }

        CartItemDTO upserted = list(ListReq.builder().id(savedId).limitSize(1).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(CartItemEventCode.CART_ITEM_UPSERTED,
                    CartItemUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(null)
                            .build());
        }
        return UpsertDTO.builder()
                .cartItem(upserted)
                .build();
    }

    private CartItem findExisting(CartItem item) {
        var q = Wrappers.<CartItem>lambdaQuery()
                .eq(CartItem::getMemberId, item.getMemberId())
                .eq(CartItem::getStoreId, item.getStoreId())
                .eq(CartItem::getSkuId, item.getSkuId())
                .last("limit 1");
        if (item.getDeliveryType() != null) {
            q.eq(CartItem::getDeliveryType, item.getDeliveryType());
        } else {
            q.isNull(CartItem::getDeliveryType);
        }
        // 承运商不同的同款商品不合并，保证行级承运商在购物车里可见、可改
        if (item.getSupplierType() != null) {
            q.eq(CartItem::getSupplierType, item.getSupplierType());
        } else {
            q.isNull(CartItem::getSupplierType);
        }
        return baseMapper.selectOne(q);
    }

    @Override
    public void select(SelectReq req) {
        Zssert.checkNonNull(req.getMemberId(), "会员不能为空");
        Zssert.checkNotEmpty(req.getIds(), "购物车项不能为空");
        List<CartItem> items = baseMapper.selectList(Wrappers.<CartItem>lambdaQuery()
                .eq(CartItem::getMemberId, req.getMemberId())
                .in(CartItem::getId, req.getIds())
                .last("limit 10000"));
        Zssert.check(items.size() == req.getIds().size(),
                ResultCode.INVALID_PARAMS, "购物车项不存在或不属于当前会员");
        List<CartItem> updates = items.stream().map(e -> {
            long feature = req.isSelected()
                    ? BitMask.enableBits(e.getFeature(), CartItem.Feature.SELECTED)
                    : BitMask.disableBits(e.getFeature(), CartItem.Feature.SELECTED);
            return CartItem.builder().id(e.getId()).feature(feature)
                    .modifier(req.getOperator().getOperatorName())
                    .modifierId(req.getOperator().getOperatorId())
                    .build();
        }).collect(Collectors.toList());
        updateBatchById(updates);
    }

    @Override
    public void remove(RemoveReq req) {
        Zssert.checkNonNull(req.getMemberId(), "会员不能为空");
        Zssert.checkNotEmpty(req.getIds(), "购物车项不能为空");
        baseMapper.delete(Wrappers.<CartItem>lambdaQuery()
                .eq(CartItem::getMemberId, req.getMemberId())
                .in(CartItem::getId, req.getIds()));
    }

    @Override
    public void clear(ClearReq req) {
        Zssert.checkNonNull(req.getMemberId(), "会员不能为空");
        var q = Wrappers.<CartItem>lambdaQuery()
                .eq(CartItem::getMemberId, req.getMemberId());
        if (!CollectionUtils.isEmpty(req.getIds())) {
            q.in(CartItem::getId, req.getIds());
        } else if (req.getStoreId() != null) {
            q.eq(CartItem::getStoreId, req.getStoreId());
        }
        baseMapper.delete(q);
    }

    @Override
    public SettleDTO settle(SettleReq req) {
        Zssert.checkNonNull(req.getMemberId(), "会员不能为空");
        Zssert.checkNonNull(req.getStoreId(), "门店不能为空");

        var q = Wrappers.<CartItem>lambdaQuery()
                .eq(CartItem::getMemberId, req.getMemberId())
                .eq(CartItem::getStoreId, req.getStoreId())
                .last("limit 10000");
        if (!CollectionUtils.isEmpty(req.getCartItemIds())) {
            q.in(CartItem::getId, req.getCartItemIds());
        }
        List<CartItem> cartItems = baseMapper.selectList(q);
        if (!CollectionUtils.isEmpty(req.getCartItemIds())) {
            Zssert.check(cartItems.size() == req.getCartItemIds().size(),
                    ResultCode.INVALID_PARAMS, "购物车项不存在或不属于当前会员/门店");
        }
        List<CartItem> selected = cartItems.stream()
                .filter(e -> CartItem.Feature.SELECTED.isEnabled(e.getFeature()))
                .collect(Collectors.toList());
        Zssert.checkNotEmpty(selected, ResultCode.INVALID_PARAMS, "没有已勾选的购物车项");

        ReceiverAddressDTO addr = resolveAddress(req.getMemberId(), req.getReceiverAddressId());

        Set<Long> skuIds = selected.stream().map(CartItem::getSkuId).collect(Collectors.toSet());
        Map<Long, SpuSku> skus = skuService.list(SpuSkuService.ListReq.builder()
                        .ids(skuIds)
                        .status(EnableEnum.ENABLE)
                        .limitSize(skuIds.size())
                        .build())
                .stream().collect(Collectors.toMap(SpuSku::getId, e -> e, (a, b) -> a));

        SpuSku.DeliveryType addressDefault = addr != null
                ? SpuSku.DeliveryType.EXPRESS : SpuSku.DeliveryType.PICKUP;
        List<SettleItemDTO> items = selected.stream().map(ci -> {
            SpuSku sku = skus.get(ci.getSkuId());
            Zssert.checkNonNull(sku, ResultCode.INVALID_PARAMS, "商品[{}]不存在或已下架", ci.getSkuId());
            Zssert.checkNonNull(sku.getPrice(), ResultCode.INVALID_PARAMS, "商品[{}]未设置售价", sku.getMdSkuName());
            SpuSku.DeliveryType rowType = resolveDeliveryType(sku, ci.getDeliveryType(), addressDefault);
            // 预结算与下单同口径：优先购物车行指定的承运商，未指定时按启用档案解析
            var rowSupplier = rowType == SpuSku.DeliveryType.EXPRESS
                    ? (ci.getSupplierType() != null ? ci.getSupplierType()
                    : logisticsSupplierService.defaultType())
                    : null;
            String deliverCode;
            if (rowSupplier != null) {
                deliverCode = rowSupplier.name();
            } else if (rowType == SpuSku.DeliveryType.VIRTUAL) {
                deliverCode = Optional.ofNullable(sku.getDeliverCode()).orElse("");
            } else {
                deliverCode = "";
            }
            BigDecimal amount = sku.getPrice().multiply(BigDecimal.valueOf(ci.getQuantity()));
            return SettleItemDTO.builder()
                    .cartItemId(ci.getId())
                    .skuId(sku.getId())
                    .spuId(sku.getSpuId())
                    .name(sku.getMdSkuName())
                    .code(sku.getMdSkuCode())
                    .image(sku.getMdSkuImage())
                    .price(sku.getPrice())
                    .itemType(sku.getType() != null ? sku.getType() : SpuSku.ProductType.PHYSICAL)
                    .quantity(ci.getQuantity())
                    .amount(amount)
                    .deliveryType(rowType)
                    .supplierType(rowSupplier)
                    .deliverCode(deliverCode)
                    .remark(ci.getRemark())
                    .build();
        }).collect(Collectors.toList());

        BigDecimal itemAmount = items.stream().map(SettleItemDTO::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal freightAmount = BigDecimal.ZERO;
        List<DiscountDTO> discounts = Optional.ofNullable(req.getDiscounts()).orElse(List.of());
        BigDecimal discountAmount = discounts.stream().map(DiscountDTO::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalAmount = itemAmount.add(freightAmount);
        BigDecimal payAmount = totalAmount.subtract(discountAmount);
        Zssert.check(payAmount.signum() >= 0, ResultCode.INVALID_PARAMS, "应付金额不能为负，请检查优惠金额");
        return SettleDTO.builder()
                .memberId(req.getMemberId())
                .storeId(req.getStoreId())
                .items(items)
                .receiverAddress(addr)
                .freightAmount(freightAmount)
                .discounts(discounts)
                .discountAmount(discountAmount)
                .itemAmount(itemAmount)
                .totalAmount(totalAmount)
                .payAmount(payAmount)
                .build();
    }

    /**
     * 解析实物行的履约方式：与 order 下单同一套逻辑（虚拟商品恒 VIRTUAL，实物行按 SKU 可用方式校验 / 选取）。
     */
    private SpuSku.DeliveryType resolveDeliveryType(SpuSku sku, SpuSku.DeliveryType rowOverride,
                                                  SpuSku.DeliveryType addressDefault) {
        Set<SpuSku.DeliveryType> available = sku.resolveAvailableDeliveryTypes();
        if (rowOverride != null && rowOverride != SpuSku.DeliveryType.VIRTUAL) {
            Zssert.check(available.contains(rowOverride), ResultCode.INVALID_PARAMS,
                    "商品[{}]不支持履约方式[{}]，可选：{}", sku.getMdSkuName(), rowOverride, available);
            return rowOverride;
        }
        if (available.contains(addressDefault)) {
            return addressDefault;
        }
        return available.iterator().next();
    }

    private ReceiverAddressDTO resolveAddress(Long memberId, Long addressId) {
        if (addressId == null) {
            return null;
        }
        MemberApi.AddressVO addr = memberApi.listAddresses(MemberApi.AddressListReq.builder()
                        .id(addressId)
                        .memberId(memberId)
                        .status(EnableEnum.ENABLE)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("收货地址不存在或已停用"));
        return ReceiverAddressDTO.builder()
                .id(addr.getId())
                .receiverName(addr.getReceiverName())
                .receiverPhone(addr.getReceiverPhone())
                .province(addr.getProvince())
                .provinceCode(addr.getProvinceCode())
                .city(addr.getCity())
                .cityCode(addr.getCityCode())
                .district(addr.getDistrict())
                .districtCode(addr.getDistrictCode())
                .town(addr.getTown())
                .townCode(addr.getTownCode())
                .detail(addr.getDetail())
                .build();
    }

    @Override
    public IPage<CartItemDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<CartItem> wrapper = buildWrapper(req);
        IPage<CartItem> page = page(PageConverter.toMybatis(req, CartItem.class), wrapper);

        IPage<CartItemDTO> res = page.convert(beanConverter::fromCartItem);
        if (res.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<CartItemDTO> list(ListReq req) {
        QueryWrapper<CartItem> wrapper = buildWrapper(req)
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<CartItemDTO> list = list(wrapper).stream()
                .map(beanConverter::fromCartItem)
                .collect(Collectors.toList());
        assemble(list, req);
        return list;
    }

    /**
     * 勾选（selected）走特性位，无法用普通等值条件表达，这里用位运算 SQL 过滤。
     */
    private QueryWrapper<CartItem> buildWrapper(ListReq req) {
        QueryWrapper<CartItem> wrapper = req.toQueryWrapper();
        if (Boolean.TRUE.equals(req.getSelected())) {
            wrapper.apply("(`feature` & 1) = 1");
        } else if (Boolean.FALSE.equals(req.getSelected())) {
            wrapper.apply("(`feature` & 1) = 0");
        }
        return wrapper;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(CartItem.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据批量回查：needSku 时按 skuId IN 回查 SKU 概要，禁止循环查库。
     */
    private void assemble(List<CartItemDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedSku())) {
            return;
        }
        Set<Long> skuIds = records.stream().map(CartItem::getSkuId).collect(Collectors.toSet());
        if (skuIds.isEmpty()) {
            return;
        }
        Map<Long, SpuSku> skuMap = skuService.list(SpuSkuService.ListReq.builder()
                        .ids(skuIds)
                        .limitSize(skuIds.size())
                        .build())
                .stream().collect(Collectors.toMap(SpuSku::getId, e -> e, (a, b) -> a));
        records.forEach(e -> Optional.ofNullable(skuMap.get(e.getSkuId()))
                .ifPresent(s -> e.setSkuSummary(toSummary(s))));
    }

    private SpuSkuSummaryDTO toSummary(SpuSku s) {
        return SpuSkuSummaryDTO.builder()
                .skuId(s.getId())
                .name(s.getMdSkuName())
                .code(s.getMdSkuCode())
                .image(s.getMdSkuImage())
                .price(s.getPrice())
                .itemType(s.getType() != null ? s.getType() : SpuSku.ProductType.PHYSICAL)
                .deliveryMethods(new ArrayList<>(s.resolveAvailableDeliveryTypes()))
                .build();
    }
}
