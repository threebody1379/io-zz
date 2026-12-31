package io.zz.wms.stocktake.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.stocktake.domain.StockCheckItem;
import org.apache.ibatis.annotations.Mapper;

/** 盘点明细子表 Mapper：无 tenant_id，所有查询必须先经父单确认归属。 */
@Mapper
public interface StockCheckItemMapper extends BaseMapper<StockCheckItem> {
}
