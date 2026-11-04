package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 售后明细 Mapper。
 */
@Mapper
public interface OrderAfterSaleItemMapper extends BaseMapper<OrderAfterSaleItem> {
}
