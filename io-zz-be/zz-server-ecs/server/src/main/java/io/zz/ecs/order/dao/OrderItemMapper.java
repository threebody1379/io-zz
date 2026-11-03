package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.OrderItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订单明细单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface OrderItemMapper extends BaseMapper<OrderItem> {
}
