package io.zz.ecs.cart.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.cart.entity.CartItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 * 批量能力（MyBatis-Plus 3.5.17）：insert(Collection) / updateById(Collection) / insertOrUpdate(Collection)。
 */
@Mapper
public interface CartItemMapper extends BaseMapper<CartItem> {
}
