package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.OrderLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订单 / 售后单操作日志（append-only，按 ref_type + ref_id 归属）：只插入与查询，不提供更新 / 删除入口。
 */
@Mapper
public interface OrderLogMapper extends BaseMapper<OrderLog> {
}
