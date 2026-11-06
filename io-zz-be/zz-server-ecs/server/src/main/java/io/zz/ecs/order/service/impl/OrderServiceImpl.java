package io.zz.ecs.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.merchant.dao.MerchantMapper;
import io.zz.ecs.merchant.dao.MerchantStoreMapper;
import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.entity.MerchantStore;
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
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.support.common.enums.Currency;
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
 * 商户 / 门店只存 ID（merchant_id / store_id），展示时按 ID 批量回查完整商户 / 门店档案（见 {@link #assemble}）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements OrderService {

    private final ApplicationContext applicationContext;
    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    /** 商户域转换器：与订单域 {@link BeanConverter} 同名，用全限定名区分 */
    private final io.zz.ecs.merchant.service.BeanConverter merchantBeanConverter;
    private final OrderItemMapper orderItemMapper;
    private final OrderDiscountMapper orderDiscountMapper;
    private final OrderPaymentMapper orderPaymentMapper;
    private final MerchantMapper merchantMapper;
    private final MerchantStoreMapper merchantStoreMapper;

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
            Order.Status oldStatus = exist.getStatus();
            Order.Status newStatus = order.getStatus();
            // 履约终态的例外：① 支付中心资金回写（退款事实不应被履约终态挡住）；
            // ② 已完成订单发起退款 / 回写退款结果，用「旧状态在可退款集合内 + 目标为退款态」双重限定，
            // 避免终态被当作通用写入旁路。
            boolean refundTransition = (newStatus == Order.Status.REFUNDING || newStatus == Order.Status.REFUNDED)
                    && oldStatus != null && Order.Status.refundAllowedFrom().contains(oldStatus);
            Zssert.check(req.isPaymentWriteback() || refundTransition
                            || !Optional.ofNullable(oldStatus).map(Order.Status::isFinal).orElse(false),
                    ResultCode.INVALID_PARAMS, "订单[{}]已终态，不能修改", exist.getOrderNo());
            // 状态机 CAS：状态变更必须可由来源状态到达；状态不变（幂等回写 / 分次退款）跳过。
            if (newStatus != null && newStatus != oldStatus) {
                Zssert.check(oldStatus != null && newStatus.getPrev().contains(oldStatus),
                        ResultCode.INVALID_PARAMS, "订单[{}]状态[{}]不能流转到[{}]",
                        exist.getOrderNo(), oldStatus, newStatus);
            }
        }
        // 资金回写只用于已有订单，且必须由调用方显式声明来源
        if (req.isPaymentWriteback()) {
            Zssert.checkNonNull(order.getId(), "资金回写必须指定订单ID");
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

        // 明细：金额与行履约方式都由后端归一，前端传的金额不信、行履约方式建单后不可改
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
                // 新建行按履约方式归一交付编码；更新行保持库中快照，避免误清已有快递行的承运商
                Sku.DeliveryType rowType = Objects.requireNonNullElseGet(e.getDeliveryType(),
                        () -> deriveDeliveryType(e));
                String deliverCode = e.getDeliverCode();
                if (e.getId() == null) {
                    if (rowType == Sku.DeliveryType.EXPRESS) {
                        deliverCode = normalizeExpressDeliverCode(deliverCode);
                    } else if (rowType == Sku.DeliveryType.PICKUP || rowType == Sku.DeliveryType.VERIFY) {
                        deliverCode = "";
                    }
                }
                return e.toBuilder()
                        .amount(amount)
                        .discountAmount(itemDiscount)
                        .payAmount(amount.subtract(itemDiscount))
                        .deliverCode(deliverCode)
                        // 建单 / 追加明细时兜底，避免行履约方式为空
                        .deliveryType(rowType)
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
            // 建单：商户 / 门店必填、明细至少一行；单号 / 状态由后端生成
            Zssert.checkNonNull(order.getMerchantId(), "商户不能为空");
            Zssert.checkNonNull(order.getStoreId(), "门店不能为空");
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
            order.setTradeScene(Objects.requireNonNullElse(order.getTradeScene(), Order.TradeScene.ONLINE));
            order.setCurrency(Objects.requireNonNullElse(order.getCurrency(), Currency.CNY));
            order.setOrderTime(Objects.requireNonNullElseGet(order.getOrderTime(), LocalDateTime::now));
            order.setPaidAmount(BigDecimal.ZERO);
            order.setRefundAmount(BigDecimal.ZERO);
        } else {
            // 创建后不可变：单号 / 商户 / 门店 / 会员 / 来源平台 / 交易场景 / 币种
            order.setOrderNo(exist.getOrderNo());
            order.setMerchantId(exist.getMerchantId());
            order.setStoreId(exist.getStoreId());
            order.setMemberId(exist.getMemberId());
            order.setSourcePlatform(exist.getSourcePlatform());
            order.setTradeScene(exist.getTradeScene());
            order.setCurrency(exist.getCurrency());
            if (req.isPaymentWriteback()) {
                // 支付 / 退款事件回写：只接受非负金额，null 表示本次不改该列（updateById 会忽略）
                if (order.getPaidAmount() != null) {
                    Zssert.check(order.getPaidAmount().signum() >= 0, ResultCode.INVALID_PARAMS,
                            "实收金额不能为负");
                }
                if (order.getRefundAmount() != null) {
                    Zssert.check(order.getRefundAmount().signum() >= 0, ResultCode.INVALID_PARAMS,
                            "已退金额不能为负");
                }
            } else {
                // 实收 / 已退只由支付中心回写，管理端 / 动作侧传值一律用库中旧值覆盖
                order.setPaidAmount(exist.getPaidAmount());
                order.setRefundAmount(exist.getRefundAmount());
            }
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
            // 应用层状态机校验基于快照，并发两请求可能同时通过；这里把状态与资金回写下沉为 DB 级 CAS：
            // 状态必须仍是读到的旧值，实收 / 已退金额只增不减，旧事件不能覆盖新值
            isChanged = nonNullContent && update(order, Wrappers.<Order>lambdaUpdate()
                    .eq(Order::getId, order.getId())
                    .eq(order.getStatus() != null && order.getStatus() != exist.getStatus(),
                            Order::getStatus, exist.getStatus())
                    .le(req.isPaymentWriteback() && order.getPaidAmount() != null,
                            Order::getPaidAmount, order.getPaidAmount())
                    .le(req.isPaymentWriteback() && order.getRefundAmount() != null,
                            Order::getRefundAmount, order.getRefundAmount()));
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
                            .deliverCode(Optional.ofNullable(e.getDeliverCode()).orElse(""))
                            .refundAmount(Optional.ofNullable(e.getRefundAmount()).orElse(BigDecimal.ZERO))
                            // 建单即待履约：行状态只由 FULFILL 动作推进，后续更新不接受前端传入
                            .fulfillStatus(OrderItem.FulfillStatus.PENDING)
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
                                // 行履约状态不接受 upsert 直改，统一走 FULFILL 动作（CAS + 聚合回写主表）
                                .fulfillStatus(null)
                                // 行履约方式建单后不可变，忽略请求传值
                                .deliveryType(null)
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
     * 行履约：校验 → CAS 批量更新行 → 由所有行聚合回写订单主表履约态 → 复用 upsert 发事件。
     * <p>
     * 聚合口径：全部 COMPLETED ⇒ 订单 COMPLETED；全部行都已发起履约但未全部完成 ⇒ SHIPPED；
     * 仍有行待履约 ⇒ FULFILLING（「虚拟先履约、实物后履约」即落在这里）。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public OrderDTO fulfill(FulfillReq req) {
        Zssert.checkNonNull(req, "履约请求不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNotEmpty(req.getItemIds(), "履约明细不能为空");
        OrderItem.FulfillStatus target = req.getTarget();
        Zssert.checkNonNull(target, "目标履约状态不能为空");
        Zssert.check(target != OrderItem.FulfillStatus.PENDING,
                ResultCode.INVALID_PARAMS, "不能把明细回退为待履约");

        OrderDTO exist = list(ListReq.builder()
                        .id(req.getOrderId())
                        .needItems(true)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("订单不存在"));

        Order.Status fromStatus = exist.getStatus();
        Zssert.check(fromStatus == Order.Status.PAID || fromStatus == Order.Status.FULFILLING
                        || fromStatus == Order.Status.SHIPPED,
                ResultCode.INVALID_PARAMS, "订单[{}]当前状态[{}]不能履约",
                exist.getOrderNo(), fromStatus == null ? "空" : fromStatus.getDesc());

        Map<Long, OrderItem> itemMap = Optional.ofNullable(exist.getItems()).orElse(List.of()).stream()
                .collect(Collectors.toMap(OrderItem::getId, e -> e, (a, b) -> a));
        req.getItemIds().forEach(itemId -> {
            OrderItem item = itemMap.get(itemId);
            Zssert.checkNonNull(item, ResultCode.INVALID_PARAMS,
                    "订单明细[{}]不存在或不属于订单[{}]", itemId, exist.getOrderNo());
            Zssert.check(target.getPrev().contains(item.getFulfillStatus()),
                    ResultCode.INVALID_PARAMS, "明细[{}]当前履约状态[{}]不能推进到[{}]",
                    itemId, item.getFulfillStatus() == null ? "空" : item.getFulfillStatus().getDesc(),
                    target.getDesc());
        });

        // CAS 条件更新：WHERE 限定仍在前置状态，避免并发重复推进；只 SET 履约状态与操作人
        OrderItem patch = OrderItem.builder()
                .fulfillStatus(target)
                .modifier(req.getOperator().getOperatorName())
                .modifierId(req.getOperator().getOperatorId())
                .build();
        int rows = orderItemMapper.update(patch, Wrappers.<OrderItem>lambdaUpdate()
                .in(OrderItem::getId, req.getItemIds())
                .in(OrderItem::getFulfillStatus, target.getPrev()));
        Zssert.check(rows == req.getItemIds().size(),
                ResultCode.INVALID_PARAMS, "部分明细履约状态已变更，请刷新后重试");

        List<OrderItem> all = orderItemMapper.selectList(Wrappers.<OrderItem>lambdaQuery()
                .eq(OrderItem::getOrderId, exist.getId())
                .last("limit 10000"));
        Order.Status toStatus = aggregateFulfill(all, fromStatus);

        Order update = Order.builder().id(exist.getId()).status(toStatus).build();
        if (fromStatus == Order.Status.PAID && toStatus != Order.Status.PAID) {
            update.setDeliveryTime(LocalDateTime.now());
        }
        if (toStatus == Order.Status.COMPLETED) {
            update.setFinishTime(LocalDateTime.now());
        }
        return upsert(UpsertReq.builder()
                .order(update)
                .scene(Optional.ofNullable(req.getRemark()).filter(StringUtils::isNotBlank)
                        .orElse("订单明细履约"))
                .operator(req.getOperator())
                .build()).getOrder();
    }

    /**
     * 行履约方式兜底：权益商品恒 VIRTUAL；实物行缺省 PICKUP。
     * <p>
     * 主表 {@code deliveryType} 已移除（行级 {@link OrderItem#deliveryType} 为唯一权威），
     * 新增 / 追加明细时行履约方式应在下单流程按 SKU 可用方式确定，此处仅兜底避免空值。
     */
    private Sku.DeliveryType deriveDeliveryType(OrderItem item) {
        if (item.getItemType() != null && item.getItemType().isVirtual()) {
            return Sku.DeliveryType.VIRTUAL;
        }
        return Sku.DeliveryType.PICKUP;
    }

    /**
     * 快递行交付编码归一：存 {@code tms_supplier.type} 的枚举 name（SF / MOCK），缺省 SF。
     * 非法值在建单 / 追加明细时拒绝，避免履约建快递单时按类型找不到供应商档案。
     */
    private String normalizeExpressDeliverCode(String code) {
        String value = StringUtils.isBlank(code) ? LogisticsSupplier.Type.SF.name() : code;
        try {
            return LogisticsSupplier.Type.valueOf(value).name();
        } catch (IllegalArgumentException e) {
            throw ResultCode.INVALID_PARAMS.toException("快递发货行的承运商类型[{}]不支持", value);
        }
    }

    /**
     * 由所有行履约状态聚合订单主状态。
     * <p>
     * 行状态只进不退，故聚合结果单调；SHIPPED 之后不会回退到 FULFILLING，与 {@link Order.Status} 的 CAS 不冲突。
     */
    private Order.Status aggregateFulfill(List<OrderItem> items, Order.Status current) {
        if (items.isEmpty()) {
            return current;
        }
        boolean allCompleted = items.stream()
                .allMatch(e -> e.getFulfillStatus() == OrderItem.FulfillStatus.COMPLETED);
        if (allCompleted) {
            return Order.Status.COMPLETED;
        }
        boolean anyPending = items.stream()
                .anyMatch(e -> e.getFulfillStatus() != OrderItem.FulfillStatus.COMPLETED
                        && e.getFulfillStatus() != OrderItem.FulfillStatus.FULFILLING);
        if (anyPending) {
            // 仍有行待履约：部分履约；已到 SHIPPED 时保持，避免状态回退
            return current == Order.Status.SHIPPED ? Order.Status.SHIPPED : Order.Status.FULFILLING;
        }
        return Order.Status.SHIPPED;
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
     * 商户 / 门店编码与名称不在订单表冗余，needMerchant=true 时按 merchant_id、store_id 各一次 IN 回查。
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
                                .in(Merchant::getId, merchantIds)
                                .last("limit 10000"))
                        .stream()
                        .collect(Collectors.toMap(Merchant::getId, e -> e, (a, b) -> a));
                records.forEach(e -> Optional.ofNullable(merchants.get(e.getMerchantId()))
                        .ifPresent(m -> e.setMerchant(merchantBeanConverter.fromMerchant(m))));
            }
            Set<Long> storeIds = records.stream()
                    .map(Order::getStoreId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!storeIds.isEmpty()) {
                Map<Long, MerchantStore> stores = merchantStoreMapper.selectList(Wrappers.<MerchantStore>lambdaQuery()
                                .in(MerchantStore::getId, storeIds)
                                .last("limit 10000"))
                        .stream()
                        .collect(Collectors.toMap(MerchantStore::getId, e -> e, (a, b) -> a));
                records.forEach(e -> Optional.ofNullable(stores.get(e.getStoreId()))
                        .ifPresent(s -> e.setStore(merchantBeanConverter.fromMerchantStore(s))));
            }
        }
    }
}
