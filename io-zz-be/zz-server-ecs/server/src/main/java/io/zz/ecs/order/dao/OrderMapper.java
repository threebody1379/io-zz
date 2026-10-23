package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.Order;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {
}
