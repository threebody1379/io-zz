package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.OrderLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订单操作日志（append-only）：只插入与查询，不提供更新 / 删除入口。
 */
@Mapper
public interface OrderLogMapper extends BaseMapper<OrderLog> {
}
