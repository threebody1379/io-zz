package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.Order;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订单主表单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface OrderMapper extends BaseMapper<Order> {
}
