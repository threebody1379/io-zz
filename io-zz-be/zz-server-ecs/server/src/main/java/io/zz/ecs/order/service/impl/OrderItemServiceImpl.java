package io.zz.ecs.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.order.dao.OrderItemMapper;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.service.BeanConverter;
import io.zz.ecs.order.service.OrderItemService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 订单明细单表维护：只写履约单号与行履约状态，不发事件。
 * <p>
 * 明细由 {@code OrderService#upsert} 在建单 / 追加时创建，本服务只做已有行的条件更新；
 * 上游（{@code FulfillCallbackExecutor}）据 {@code UpsertDTO.changed} 决定是否继续聚合并刷新订单主状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderItemServiceImpl extends ServiceImpl<OrderItemMapper, OrderItem>
        implements OrderItemService {

    private final BeanConverter beanConverter;

    @Override
    public IPage<OrderItemDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<OrderItem> wrapper = req.toQueryWrapper();
        IPage<OrderItem> page = page(PageConverter.toMybatis(req, OrderItem.class), wrapper);
        return page.convert(beanConverter::fromOrderItem);
    }

    @Override
    public List<OrderItemDTO> list(ListReq req) {
        QueryWrapper<OrderItem> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(OrderItem::getId);
        }
        return list(wrapper).stream()
                .map(beanConverter::fromOrderItem)
                .collect(Collectors.toList());
    }

    /**
     * 条件更新：SET 只取 {@code fulfillStatus} / {@code fulfillNo} 与操作人，
     * 金额、商品快照、履约方式等建单字段一律不接受修改。
     * <p>
     * CAS 条件拼在 WHERE：并发重复履约时只有第一个消费者能命中，其余返回 {@code changed=false}。
     * JSON 列由 {@code OrderItem} 上的 {@code Jackson3TypeHandler} 序列化。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "明细更新请求不能为空");
        OrderItem item = req.getItem();
        Zssert.checkNonNull(item, "订单明细不能为空");
        Zssert.checkNonNull(item.getId(), "订单明细ID不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.check(list(ListReq.builder().id(item.getId()).limitSize(1).build())
                        .stream().findFirst().isPresent(),
                ResultCode.ENTITY_NOT_FOUND, "订单明细不存在");

        OrderItem patch = OrderItem.builder()
                .id(item.getId())
                .fulfillStatus(item.getFulfillStatus())
                .fulfillNo(item.getFulfillNo())
                .modifier(req.getOperator().getOperatorName())
                .modifierId(req.getOperator().getOperatorId())
                .build();
        UpdateWrapper<OrderItem> updater = Wrappers.<OrderItem>update()
                .eq("id", item.getId());
        if (!CollectionUtils.isEmpty(req.getExpectFulfillStatuses())) {
            updater.in(EntityColumnUtils.columnOf(OrderItem.class, "fulfillStatus"), req.getExpectFulfillStatuses());
        }
        if (!CollectionUtils.isEmpty(req.getExpectNullFields())) {
            req.getExpectNullFields().forEach(e -> updater.isNull(EntityColumnUtils.columnOf(OrderItem.class, e)));
        }
        boolean changed = baseMapper.update(patch, updater) > 0;

        // 显式置空：条件更新同样忽略 null 字段，按声明的 Java 属性名转列名后单独 update
        if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
            UpdateWrapper<OrderItem> nullUpdater = Wrappers.<OrderItem>update()
                    .eq("id", item.getId());
            req.getUpdateNullFields().forEach(e -> nullUpdater.set(EntityColumnUtils.columnOf(OrderItem.class, e), null));
            changed = update(nullUpdater) || changed;
        }

        OrderItemDTO upserted = list(ListReq.builder().id(item.getId()).limitSize(1).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .changed(changed)
                .item(upserted)
                .build();
    }
}
