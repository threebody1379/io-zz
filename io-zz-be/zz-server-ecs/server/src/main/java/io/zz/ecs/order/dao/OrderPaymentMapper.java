package io.zz.ecs.order.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.order.entity.OrderPayment;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订单支付单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 * <p>
 * 收款记录由支付中心回写（{@code pay_order} 支付成功事件），管理端只读。
 */
@Mapper
public interface OrderPaymentMapper extends BaseMapper<OrderPayment> {
}
