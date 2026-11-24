package io.zz.wms.core.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.core.domain.StockFreeze;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface StockFreezeMapper extends BaseMapper<StockFreeze> {
}
