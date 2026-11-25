package io.zz.wms.stocktake.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.stocktake.domain.StockCheck;
import org.apache.ibatis.annotations.Mapper;

/** 单表 CRUD 直接用 BaseMapper，不写 XML。 */
@Mapper
public interface StockCheckMapper extends BaseMapper<StockCheck> {
}
