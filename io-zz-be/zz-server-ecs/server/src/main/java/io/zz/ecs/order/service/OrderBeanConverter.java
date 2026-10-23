package io.zz.ecs.order.service;

import io.zz.ecs.order.entity.Order;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OrderBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OrderService.OrderDTO fromOrder(Order order);
}
