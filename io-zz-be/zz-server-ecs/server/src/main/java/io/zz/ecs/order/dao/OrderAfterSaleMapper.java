package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.OrderAfterSale;
import org.apache.ibatis.annotations.Mapper;

/**
 * 售后单 Mapper。
 */
@Mapper
public interface OrderAfterSaleMapper extends BaseMapper<OrderAfterSale> {
}
