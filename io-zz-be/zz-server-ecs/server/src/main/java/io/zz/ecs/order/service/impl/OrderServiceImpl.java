package io.zz.ecs.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.merchant.dao.MerchantMapper;
import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.order.dao.OrderDiscountMapper;
import io.zz.ecs.order.dao.OrderItemMapper;
import io.zz.ecs.order.dao.OrderMapper;
import io.zz.ecs.order.dao.OrderPaymentMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderDiscount;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderPayment;
import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderUpsertedPayload;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.BeanConverter;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 订单中心：主表只承载订单级汇总，金额事实来源是明细（order_item）与优惠（order_discount）；
 * 收款记录（order_payment）只由支付中心回写，本服务只读。
 * <p>
 * 商户只存 merchant_id，门店编码 / 名称展示时按 ID 回查商户档案（见 {@link #assemble}）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements OrderService {

    private final ApplicationContext applicationContext;
    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final OrderItemMapper orderItemMapper;
    private final OrderDiscountMapper orderDiscountMapper;
    private final OrderPaymentMapper orderPaymentMapper;
    private final MerchantMapper merchantMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Order order = req.getOrder();
        Zssert.checkNonNull(order, "订单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        OrderDTO exist = Optional.ofNullable(order.getId())
                .map(e -> list(ListReq.builder().id(e).needItems(true).needDiscounts(true).build())
                        .stream().findFirst().orElse(null))
                .orElse(null);
        if (order.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "订单不存在");
            // 终态订单（已完成 / 已取消 / 已关闭 / 已退款）不再接受任何变更
            Zssert.check(!Optional.ofNullable(exist.getStatus()).map(Order.Status::isFinal).orElse(false),
                    ResultCode.INVALID_PARAMS, "订单[{}]已终态，不能修改", exist.getOrderNo());
        }

        // 特性位：基于库中旧值叠加
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Order::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            order.setFeature(feature);
        }

        // 明细：小计 / 实付由后端按「单价 × 数量 - 行优惠」计算，前端传的金额不信
        if (req.getItems() != null) {
            Zssert.checkNotEmpty(req.getItems(), "订单明细不能为空");
            req.setItems(req.getItems().stream().map(e -> {
                Zssert.checkNonNull(e.getPrice(), "商品单价不能为空");
                Zssert.check(e.getQuantity() != null && e.getQuantity() > 0,
                        ResultCode.INVALID_PARAMS, "商品数量必须大于 0");
                BigDecimal amount = e.getPrice().multiply(BigDecimal.valueOf(e.getQuantity()));
                BigDecimal itemDiscount = Optional.ofNullable(e.getDiscountAmount()).orElse(BigDecimal.ZERO);
                Zssert.check(itemDiscount.compareTo(amount) <= 0, ResultCode.INVALID_PARAMS,
                        "商品[{}]的行优惠不能大于小计金额", e.getProductName());
                return e.toBuilder()
                        .amount(amount)
                        .discountAmount(itemDiscount)
                        .payAmount(amount.subtract(itemDiscount))
                        .build();
            }).collect(Collectors.toList()));
        }
        // 优惠：金额一律正数，退款冲销走 refundAmount
        if (req.getDiscounts() != null) {
            req.setDiscounts(req.getDiscounts().stream().map(e -> {
                Zssert.check(e.getAmount() != null && e.getAmount().compareTo(BigDecimal.ZERO) > 0,
                        ResultCode.INVALID_PARAMS, "优惠金额必须大于 0");
                return e.toBuilder()
                        .type(Objects.requireNonNullElse(e.getType(), OrderDiscount.Type.OTHER))
                        .bearer(Objects.requireNonNullElse(e.getBearer(), OrderDiscount.Bearer.OTHER))
                        .build();
            }).collect(Collectors.toList()));
        }

        if (order.getId() == null) {
            // 建单：商户必填、明细至少一行；单号 / 状态由后端生成
            Zssert.checkNonNull(order.getMerchantId(), "商户不能为空");
            Zssert.checkNotEmpty(req.getItems(), "订单明细不能为空");
            if (StringUtils.isBlank(order.getOrderNo())) {
                order.setOrderNo(Order.ORDER_NO_PREFIX + IdWorker.getIdStr());
            } else {
                Zssert.check(count(Wrappers.<Order>lambdaQuery()
                                .eq(Order::getOrderNo, order.getOrderNo())) == 0,
                        ResultCode.INVALID_PARAMS, "订单号[{}]已存在", order.getOrderNo());
            }
            order.setStatus(Order.Status.PENDING);
            order.setPayStatus(Order.PayStatus.UNPAID);
            order.setSourcePlatform(Objects.requireNonNullElse(order.getSourcePlatform(), Order.Platform.SELF));
            order.setOrderType(Objects.requireNonNullElse(order.getOrderType(), Order.OrderType.OTHER));
            order.setTradeScene(Objects.requireNonNullElse(order.getTradeScene(), Order.TradeScene.ONLINE));
            order.setCurrency(Objects.requireNonNullElse(order.getCurrency(), Order.Currency.CNY));
            order.setOrderTime(Objects.requireNonNullElseGet(order.getOrderTime(), LocalDateTime::now));
            order.setPaidAmount(BigDecimal.ZERO);
            order.setRefundAmount(BigDecimal.ZERO);
        } else {
            // 创建后不可变：单号 / 商户 / 会员 / 订单类型 / 来源平台 / 交易场景 / 币种
            order.setOrderNo(exist.getOrderNo());
            order.setMerchantId(exist.getMerchantId());
            order.setMemberId(exist.getMemberId());
            order.setOrderType(exist.getOrderType());
            order.setSourcePlatform(exist.getSourcePlatform());
            order.setTradeScene(exist.getTradeScene());
            order.setCurrency(exist.getCurrency());
            // 实收 / 已退只由支付中心回写，不接受管理端直接改
            order.setPaidAmount(exist.getPaidAmount());
            order.setRefundAmount(exist.getRefundAmount());
        }

        // 金额口径：item_amount 取明细小计之和，discount_amount 取优惠之和，其余按公式推导
        BigDecimal itemAmount = Optional.ofNullable(req.getItems())
                .map(items -> items.stream().map(OrderItem::getAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add))
                .orElseGet(() -> Optional.ofNullable(exist).map(Order::getItemAmount).orElse(BigDecimal.ZERO));
        BigDecimal discountAmount = Optional.ofNullable(req.getDiscounts())
                .map(discounts -> discounts.stream().map(OrderDiscount::getAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add))
                .orElseGet(() -> Optional.ofNullable(exist).map(Order::getDiscountAmount).orElse(BigDecimal.ZERO));
        BigDecimal freightAmount = Optional.ofNullable(order.getFreightAmount())
                .orElseGet(() -> Optional.ofNullable(exist).map(Order::getFreightAmount).orElse(BigDecimal.ZERO));
        order.setItemAmount(itemAmount);
        order.setFreightAmount(freightAmount);
        order.setDiscountAmount(discountAmount);
        order.setTotalAmount(itemAmount.add(freightAmount));
        order.setPayAmount(order.getTotalAmount().subtract(discountAmount));
        Zssert.check(order.getPayAmount().compareTo(BigDecimal.ZERO) >= 0, ResultCode.INVALID_PARAMS,
                "应付金额不能为负，请检查运费与优惠金额");

        boolean isChanged;
        if (order.getId() == null) {
            order.setCreator(req.getOperator().getOperatorName());
            order.setCreatorId(req.getOperator().getOperatorId());
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            if (order.getOrgId() == null) {
                order.setOrgId(req.getOperator().getOperatorOrgId());
                order.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(order);
        } else {
            // 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(order, "id");
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(order);
        }

        // 明细落库：insert / update 分两批，外键不可改，订单号随主表快照
        if (req.getItems() != null) {
            List<OrderItem> inserts = req.getItems().stream()
                    .filter(e -> e.getId() == null)
                    .map(e -> e.toBuilder()
                            .orderId(order.getId())
                            .orderNo(order.getOrderNo())
                            .skuId(Optional.ofNullable(e.getSkuId()).orElse(0L))
                            .spuId(Optional.ofNullable(e.getSpuId()).orElse(0L))
                            .refundAmount(Optional.ofNullable(e.getRefundAmount()).orElse(BigDecimal.ZERO))
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build())
                    .collect(Collectors.toList());
            if (!inserts.isEmpty()) {
                orderItemMapper.insert(inserts);
                isChanged = true;
            }
            List<OrderItem> updates = req.getItems().stream()
                    .filter(e -> e.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getOrderId() == null, ResultCode.INVALID_PARAMS, "订单明细所属订单不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());
            if (!updates.isEmpty()) {
                orderItemMapper.updateById(updates);
                isChanged = true;
            }
        }

        // 优惠落库：与明细同构，null 表示不修改，空列表表示清空（主表 discount_amount 同步为 0）
        if (req.getDiscounts() != null) {
            List<OrderDiscount> inserts = req.getDiscounts().stream()
                    .filter(e -> e.getId() == null)
                    .map(e -> e.toBuilder()
                            .orderId(order.getId())
                            .orderNo(order.getOrderNo())
                            .refundAmount(Optional.ofNullable(e.getRefundAmount()).orElse(BigDecimal.ZERO))
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build())
                    .collect(Collectors.toList());
            if (!inserts.isEmpty()) {
                orderDiscountMapper.insert(inserts);
                isChanged = true;
            }
            List<OrderDiscount> updates = req.getDiscounts().stream()
                    .filter(e -> e.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getOrderId() == null, ResultCode.INVALID_PARAMS, "优惠明细所属订单不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());
            if (!updates.isEmpty()) {
                orderDiscountMapper.updateById(updates);
                isChanged = true;
            }
        }

        OrderDTO upserted = list(ListReq.builder()
                .id(order.getId())
                .needItems(true)
                .needDiscounts(true)
                .needPayments(true)
                .needMerchant(true)
                .build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OrderEventCode.ORDER_UPSERTED, OrderUpsertedPayload.builder()
                    .newValue(upserted)
                    .oldValue(exist)
                    .build());
        }
        return UpsertDTO.builder()
                .order(upserted)
                .build();
    }

    /**
     * 动作统一入口：加载订单后按 Action 取对应处理器，处理器共用同一个 ProcessContext。
     * <p>
     * 所有动作在同一个事务内执行，处理器抛错整体回滚（事件默认在事务提交后发送）；
     * 下单（CREATE）尚无订单可加载，不预加载。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public OrderProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        OrderProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        OrderDTO order = action.isLoadOrder() ? requireOrder(req.getId(), req.getOrderNo()) : null;
        OrderProcessor processor = applicationContext.getBean(action.getProcessor());
        return processor.process(OrderProcessor.ProcessContext.builder()
                .action(action)
                .order(order)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
    }

    /**
     * 按 ID 或订单号加载订单（含明细），id 优先：两个条件同时传时若都拼进查询会取交集。
     */
    private OrderDTO requireOrder(Long id, String orderNo) {
        Zssert.isTrue(id != null || StringUtils.isNotBlank(orderNo), "订单ID与订单号不能同时为空");
        return list(ListReq.builder()
                .id(id)
                .orderNo(id == null ? orderNo : null)
                .needItems(true)
                .limitSize(1)
                .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("订单不存在"));
    }

    @Override
    public IPage<OrderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Order> wrapper = req.toQueryWrapper();
        IPage<Order> page = page(PageConverter.toMybatis(req, Order.class), wrapper);

        IPage<OrderDTO> res = page.convert(beanConverter::fromOrder);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<OrderDTO> list(ListReq req) {
        QueryWrapper<Order> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            // 订单默认按下单时间倒序，同秒内按 id 倒序，保证分页稳定
            wrapper.lambda().orderByDesc(Order::getOrderTime).orderByDesc(Order::getId);
        }
        List<OrderDTO> records = list(wrapper).stream()
                .map(beanConverter::fromOrder)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Order.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     * <p>
     * 门店编码 / 名称不在订单表冗余，needMerchant=true 时按 merchant_id 一次 IN 回查。
     */
    private void assemble(List<OrderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Long> orderIds = records.stream().map(OrderDTO::getId).toList();
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<OrderItem>> items = orderItemMapper.selectList(Wrappers.<OrderItem>lambdaQuery()
                            .in(OrderItem::getOrderId, orderIds)
                            .last("limit 10000")
                            .orderByAsc(OrderItem::getId))
                    .stream()
                    .collect(Collectors.groupingBy(OrderItem::getOrderId));
            records.forEach(e -> e.setItems(items.getOrDefault(e.getId(), List.of())));
        }
        if (BooleanUtils.isTrue(req.getNeedDiscounts())) {
            Map<Long, List<OrderDiscount>> discounts = orderDiscountMapper.selectList(
                            Wrappers.<OrderDiscount>lambdaQuery()
                                    .in(OrderDiscount::getOrderId, orderIds)
                                    .last("limit 10000")
                                    .orderByAsc(OrderDiscount::getId))
                    .stream()
                    .collect(Collectors.groupingBy(OrderDiscount::getOrderId));
            records.forEach(e -> e.setDiscounts(discounts.getOrDefault(e.getId(), List.of())));
        }
        if (BooleanUtils.isTrue(req.getNeedPayments())) {
            Map<Long, List<OrderPayment>> payments = orderPaymentMapper.selectList(
                            Wrappers.<OrderPayment>lambdaQuery()
                                    .in(OrderPayment::getOrderId, orderIds)
                                    .last("limit 10000")
                                    .orderByAsc(OrderPayment::getId))
                    .stream()
                    .collect(Collectors.groupingBy(OrderPayment::getOrderId));
            records.forEach(e -> e.setPayments(payments.getOrDefault(e.getId(), List.of())));
        }
        if (BooleanUtils.isTrue(req.getNeedMerchant())) {
            Set<Long> merchantIds = records.stream()
                    .map(Order::getMerchantId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!merchantIds.isEmpty()) {
                Map<Long, Merchant> merchants = merchantMapper.selectList(Wrappers.<Merchant>lambdaQuery()
                                .in(Merchant::getId, merchantIds))
                        .stream()
                        .collect(Collectors.toMap(Merchant::getId, e -> e, (a, b) -> a));
                records.forEach(e -> Optional.ofNullable(merchants.get(e.getMerchantId())).ifPresent(m -> {
                    e.setMerchantCode(m.getCode());
                    e.setMerchantName(m.getName());
                }));
            }
        }
    }
}
