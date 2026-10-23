package io.zz.ecs.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.order.dao.OrderItemMapper;
import io.zz.ecs.order.dao.OrderMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderUpsertedPayload;
import io.zz.ecs.order.service.OrderBeanConverter;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements OrderService {

    private final EventProducer eventProducer;
    private final OrderBeanConverter beanConverter;
    private final OrderItemMapper orderItemMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Order order = req.getOrder();
        Zssert.checkNonNull(order, "订单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        OrderDTO exist = Optional.ofNullable(order.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Order::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            order.setFeature(feature);
        }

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
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(order, "id");
            order.setModifier(req.getOperator().getOperatorName());
            order.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(order);
        }

        // 子表：新增/更新分两批批量提交，必须在主表落库之后（需要 order.getId()）
        if (!CollectionUtils.isEmpty(req.getItems())) {
            List<OrderItem> inserts = req.getItems().stream().filter(p -> p.getId() == null)
                    .map(e -> e.toBuilder()
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .orderId(order.getId())
                            .build())
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(inserts)) {
                orderItemMapper.insert(inserts);
                isChanged = true;
            }

            List<OrderItem> updates = req.getItems().stream().filter(p -> p.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getOrderId() == null, ResultCode.INVALID_PARAMS, "OrderId不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(updates)) {
                orderItemMapper.updateById(updates);
                isChanged = true;
            }
        }

        OrderDTO upserted = list(ListReq.builder().id(order.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OrderEventCode.ORDER_UPSERTED,
                    OrderUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .order(upserted)
                .build();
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
        }
        List<OrderDTO> list = list(wrapper).stream()
                .map(beanConverter::fromOrder)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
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
     */
    private void assemble(List<OrderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> orderIds = records.stream().map(Order::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<OrderItem>> items = orderItemMapper.selectList(Wrappers.<OrderItem>lambdaQuery()
                            .in(OrderItem::getOrderId, orderIds)
                            .last("limit 10000")
                            .orderByAsc(OrderItem::getId)).stream()
                    .collect(Collectors.groupingBy(OrderItem::getOrderId));
            records.forEach(e -> e.setItems(items.get(e.getId())));
        }
    }
}
