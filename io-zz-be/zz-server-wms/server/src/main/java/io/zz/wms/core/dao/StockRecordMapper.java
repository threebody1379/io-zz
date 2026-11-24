package io.zz.wms.core.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.core.domain.StockRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface StockRecordMapper extends BaseMapper<StockRecord> {
}
