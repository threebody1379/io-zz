package io.zz.uc.app.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.uc.app.entity.AppItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 应用发布项Mapper
 */
@Mapper
public interface AppItemMapper extends BaseMapper<AppItem> {
}
