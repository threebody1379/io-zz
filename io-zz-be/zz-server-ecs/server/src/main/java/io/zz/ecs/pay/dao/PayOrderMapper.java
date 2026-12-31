package io.zz.ecs.pay.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.pay.entity.PayOrder;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface PayOrderMapper extends BaseMapper<PayOrder> {
}
