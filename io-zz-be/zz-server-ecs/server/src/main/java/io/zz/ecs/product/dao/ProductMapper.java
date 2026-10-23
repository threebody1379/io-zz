package io.zz.ecs.product.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.product.entity.Product;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ProductMapper extends BaseMapper<Product> {
}
