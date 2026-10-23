package io.zz.ecs.category.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.category.entity.Category;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CategoryMapper extends BaseMapper<Category> {
}
